package com.swinefeld.partyplayer.queue

import com.swinefeld.partyplayer.queue.genres.FlowState
import com.swinefeld.partyplayer.queue.genres.GenreBuckets
import com.swinefeld.partyplayer.queue.genres.GenreFlow

/** A track in the random pool. */
data class PoolTrack(
    val uri: String,
    val name: String,
    val artist: String,
    val year: Int? = null,
    val explicit: Boolean = false,
)

/** One playlist's worth of tracks, kept grouped so the picker can rotate playlists. */
data class PlaylistPool(val id: String, val name: String, val tracks: List<PoolTrack>)

data class SampleOpts(
    val artistCap: Int = Int.MAX_VALUE,
    val artistSeedCounts: Map<String, Int> = emptyMap(),
    val preferUnheard: Set<String>? = null,
    val blockedArtists: Set<String>? = null,
    val recentBuckets: Set<String>? = null,
    val bucketsFor: ((String) -> List<String>)? = null,
    val lastArtist: String? = null,
    val flowState: FlowState? = null,
)

data class PickResult(
    val uris: List<String>,
    val relaxedArtist: Boolean = false,
    val relaxedMemory: Boolean = false,
    val memoryReuseCount: Int = 0,
)

/**
 * PartyQueue-faithful sampler: playlist rotation, artist budget, skip cooldowns,
 * unheard preference, optional genre-lane flow, and graduated relaxation.
 */
object Sampler {

    private val TRACK_ID = Regex("spotify:track:([A-Za-z0-9]+)")

    fun trackId(uri: String?): String? {
        if (uri == null) return null
        val decoded = runCatching { java.net.URLDecoder.decode(uri, "UTF-8") }.getOrDefault(uri)
        return TRACK_ID.find(decoded)?.groupValues?.get(1)
    }

    fun primaryArtist(name: String?): String = GenreBuckets.primaryArtist(name)

    fun sampleSongs(
        playlists: List<PlaylistPool>,
        exclude: Set<String>,
        want: Int,
        opts: SampleOpts = SampleOpts(),
    ): List<String> {
        if (want <= 0) return emptyList()

        val artistCap = if (opts.artistCap > 0) opts.artistCap else Int.MAX_VALUE
        val artistCount = HashMap<String, Int>()
        for ((artist, count) in opts.artistSeedCounts) {
            val a = primaryArtist(artist)
            if (a.isEmpty() || count <= 0) continue
            artistCount[a] = (artistCount[a] ?: 0) + count
        }

        val preferUnheard = opts.preferUnheard
        val blockedArtists = opts.blockedArtists
        val recentBuckets = opts.recentBuckets
        val bucketsFor = opts.bucketsFor
        val useMood = !recentBuckets.isNullOrEmpty() && bucketsFor != null
        val flowState = opts.flowState
        val useFlow = flowState != null && flowState.lane.isNotBlank() && bucketsFor != null

        val chosenIds = HashSet<String>()
        val chosen = ArrayList<String>()
        var lastArtist = opts.lastArtist?.let { primaryArtist(it) }?.ifEmpty { null }

        var guard = 0
        val maxRounds = 5000
        while (chosen.size < want && guard < maxRounds) {
            guard++
            var addedThisRound = 0

            if (useFlow && flowState != null && bucketsFor != null) {
                val candidates = ArrayList<PoolTrack>()
                for (pl in playlists.shuffled()) {
                    val fresh = eligible(
                        pl.tracks, exclude, chosenIds, blockedArtists, artistCount, artistCap,
                    ).filter { GenreFlow.fitsSetPick(artistBucketsOf(it, bucketsFor), flowState) }
                    if (fresh.isEmpty()) continue
                    val ordered = orderCandidates(fresh, preferUnheard, useMood, recentBuckets, bucketsFor, lastArtist, flowState)
                    ordered.firstOrNull()?.let { candidates.add(it) }
                }
                if (candidates.isEmpty()) break
                candidates.sortWith(flowComparator(bucketsFor, flowState, lastArtist))
                val pick = candidates[0]
                accept(pick, chosen, chosenIds, artistCount, flowState, bucketsFor)
                lastArtist = primaryArtist(pick.artist)
                addedThisRound++
            } else {
                for (pl in playlists.shuffled()) {
                    if (chosen.size >= want) break
                    val fresh = eligible(pl.tracks, exclude, chosenIds, blockedArtists, artistCount, artistCap)
                    if (fresh.isEmpty()) continue
                    val ordered = orderCandidates(
                        fresh, preferUnheard, useMood, recentBuckets, bucketsFor, lastArtist, null,
                    )
                    val pick = ordered.firstOrNull() ?: continue
                    accept(pick, chosen, chosenIds, artistCount, null, bucketsFor)
                    lastArtist = primaryArtist(pick.artist)
                    addedThisRound++
                }
            }

            if (addedThisRound == 0) break
        }
        return chosen
    }

    /**
     * Pass 1: memory + artist cap. Pass 2: drop artist cap. Pass 3: drop memory
     * (skipped when [strictFill]).
     */
    fun pickWithRelaxation(
        playlists: List<PlaylistPool>,
        baseExclude: Set<String>,
        want: Int,
        recentIds: Set<String>,
        artistSeed: Map<String, Int>,
        artistCap: Int,
        strictFill: Boolean,
        blockedArtists: Set<String>? = null,
        recentBuckets: Set<String>? = null,
        bucketsFor: ((String) -> List<String>)? = null,
        lastArtist: String? = null,
        flowState: FlowState? = null,
    ): PickResult {
        val chosen = ArrayList<String>()
        val chosenIds = HashSet<String>()
        var relaxedArtist = false
        var relaxedMemory = false
        var memoryReuseCount = 0
        var last = lastArtist

        val artistByUri = HashMap<String, String>()
        for (pl in playlists) {
            for (t in pl.tracks) artistByUri[t.uri] = t.artist
        }

        fun collect(excludeSet: Set<String>, cap: Int) {
            if (chosen.size >= want) return
            val picks = sampleSongs(
                playlists,
                excludeSet,
                want - chosen.size,
                SampleOpts(
                    artistCap = cap,
                    artistSeedCounts = artistSeed,
                    preferUnheard = recentIds,
                    blockedArtists = blockedArtists,
                    recentBuckets = recentBuckets,
                    bucketsFor = bucketsFor,
                    lastArtist = last,
                    flowState = flowState,
                ),
            )
            for (uri in picks) {
                val id = trackId(uri) ?: continue
                if (id in chosenIds) continue
                chosen.add(uri)
                chosenIds.add(id)
                val a = primaryArtist(artistByUri[uri])
                if (a.isNotEmpty()) last = a
            }
        }

        // Pass 1
        collect(baseExclude + recentIds, artistCap)

        // Pass 2 — relax artist cap
        if (chosen.size < want) {
            val before = chosen.size
            collect(baseExclude + recentIds + chosenIds, Int.MAX_VALUE)
            if (chosen.size > before) relaxedArtist = true
        }

        // Pass 3 — relax song memory (unless strict)
        if (chosen.size < want && !strictFill) {
            val before = chosen.size
            collect(baseExclude + chosenIds, Int.MAX_VALUE)
            memoryReuseCount = chosen.size - before
            if (memoryReuseCount > 0) relaxedMemory = true
        }

        return PickResult(chosen, relaxedArtist, relaxedMemory, memoryReuseCount)
    }

    private fun eligible(
        tracks: List<PoolTrack>,
        exclude: Set<String>,
        chosenIds: Set<String>,
        blockedArtists: Set<String>?,
        artistCount: Map<String, Int>,
        artistCap: Int,
    ): List<PoolTrack> = tracks.filter { t ->
        val id = trackId(t.uri) ?: return@filter false
        if (id in exclude || id in chosenIds) return@filter false
        val artist = primaryArtist(t.artist)
        if (blockedArtists != null && artist.isNotEmpty() && artist in blockedArtists) return@filter false
        if ((artistCount[artist] ?: 0) >= artistCap) return@filter false
        true
    }

    private fun orderCandidates(
        fresh: List<PoolTrack>,
        preferUnheard: Set<String>?,
        useMood: Boolean,
        recentBuckets: Set<String>?,
        bucketsFor: ((String) -> List<String>)?,
        lastArtist: String?,
        flowState: FlowState?,
    ): List<PoolTrack> {
        val pool = fresh.shuffled()
        if (flowState != null && bucketsFor != null) {
            return pool.sortedWith(flowComparator(bucketsFor, flowState, lastArtist)).let { sorted ->
                // Still soft-prefer unheard among equal scores via stable secondary order
                if (preferUnheard == null) sorted
                else sorted.sortedBy { if (trackId(it.uri) in preferUnheard) 1 else 0 }
            }
        }

        val unheard = if (preferUnheard != null) {
            pool.filter { trackId(it.uri) !in preferUnheard }
        } else pool
        val heard = if (preferUnheard != null) {
            pool.filter { trackId(it.uri) in preferUnheard }
        } else emptyList()

        fun splitMood(list: List<PoolTrack>): Pair<List<PoolTrack>, List<PoolTrack>> {
            if (!useMood || recentBuckets == null || bucketsFor == null) return list to emptyList()
            val match = ArrayList<PoolTrack>()
            val other = ArrayList<PoolTrack>()
            for (t in list) {
                if (sharesMood(t, recentBuckets, bucketsFor)) match.add(t) else other.add(t)
            }
            return match to other
        }

        val (um, uo) = splitMood(unheard)
        val (hm, ho) = splitMood(heard)
        val tiers = listOf(um, uo, hm, ho).filter { it.isNotEmpty() }
        val ordered = ArrayList<PoolTrack>()
        for (tier in tiers.ifEmpty { listOf(pool) }) {
            val different = tier.filter { primaryArtist(it.artist) != lastArtist }
            ordered.addAll(if (different.isNotEmpty()) different else tier)
        }
        return ordered
    }

    private fun flowComparator(
        bucketsFor: (String) -> List<String>,
        flowState: FlowState,
        lastArtist: String?,
    ): Comparator<PoolTrack> = Comparator { a, b ->
        val sa = GenreFlow.genreFlowScore(artistBucketsOf(a, bucketsFor), flowState)
        val sb = GenreFlow.genreFlowScore(artistBucketsOf(b, bucketsFor), flowState)
        if (sb != sa) return@Comparator sb - sa
        val aDiff = if (primaryArtist(a.artist) != lastArtist) 1 else 0
        val bDiff = if (primaryArtist(b.artist) != lastArtist) 1 else 0
        bDiff - aDiff
    }

    private fun accept(
        pick: PoolTrack,
        chosen: MutableList<String>,
        chosenIds: MutableSet<String>,
        artistCount: MutableMap<String, Int>,
        flowState: FlowState?,
        bucketsFor: ((String) -> List<String>)?,
    ) {
        val id = trackId(pick.uri) ?: return
        chosenIds.add(id)
        chosen.add(pick.uri)
        val artist = primaryArtist(pick.artist)
        if (artist.isNotEmpty()) artistCount[artist] = (artistCount[artist] ?: 0) + 1
        if (flowState != null && bucketsFor != null) {
            val buckets = artistBucketsOf(pick, bucketsFor)
            flowState.lastBuckets = buckets.toSet()
            if (flowState.bridgeLeft > 0) flowState.bridgeLeft -= 1
        }
    }

    private fun artistBucketsOf(track: PoolTrack, bucketsFor: (String) -> List<String>): List<String> {
        val buckets = bucketsFor(track.artist)
        return if (buckets.isEmpty()) listOf("other") else buckets
    }

    private fun sharesMood(
        track: PoolTrack,
        recentBuckets: Set<String>,
        bucketsFor: (String) -> List<String>,
    ): Boolean {
        var buckets = bucketsFor(track.artist)
        if (buckets.isEmpty()) buckets = listOf("other")
        return buckets.any { it in recentBuckets }
    }
}
