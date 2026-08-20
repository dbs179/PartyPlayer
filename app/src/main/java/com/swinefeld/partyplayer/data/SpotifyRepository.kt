package com.swinefeld.partyplayer.data

import com.swinefeld.partyplayer.queue.ContextAnchor
import com.swinefeld.partyplayer.queue.ContextPlaylist
import com.swinefeld.partyplayer.queue.DiscoverMixer
import com.swinefeld.partyplayer.queue.HistoryEntry
import com.swinefeld.partyplayer.queue.MixItem
import com.swinefeld.partyplayer.queue.PlayHistory
import com.swinefeld.partyplayer.queue.PlaylistPool
import com.swinefeld.partyplayer.queue.PoolTrack
import com.swinefeld.partyplayer.queue.QueueOrigin
import com.swinefeld.partyplayer.queue.QueueSettings
import com.swinefeld.partyplayer.queue.SameArtistBatch
import com.swinefeld.partyplayer.queue.Sampler
import com.swinefeld.partyplayer.queue.TrackOrigin
import com.swinefeld.partyplayer.queue.genres.DecadePacks
import com.swinefeld.partyplayer.queue.genres.DiscoverService
import com.swinefeld.partyplayer.queue.genres.DiscoverySeed
import com.swinefeld.partyplayer.queue.genres.DiscoveredTrack
import com.swinefeld.partyplayer.queue.genres.EraHitsService
import com.swinefeld.partyplayer.queue.genres.FlowState
import com.swinefeld.partyplayer.queue.genres.GenreBuckets
import com.swinefeld.partyplayer.queue.genres.GenreCache
import com.swinefeld.partyplayer.queue.genres.GenreFlow
import com.swinefeld.partyplayer.queue.genres.LaneHitsService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import android.content.Context
import android.util.Log

class NoActiveDeviceException : Exception(
    "No active Spotify device. Open Spotify / press play first.",
)

class NoMatchingGenresException : Exception(
    "No songs match this mix.",
)

class NeedsReauthException : Exception(
    "Log out and Connect Spotify again so Party Player can update your X - Party Player playlist.",
)

/** High-level Spotify data operations, mirroring PartyQueue's spotify.js + sonos.js queue parts. */
class SpotifyRepository(
    context: Context,
    private val api: SpotifyApi,
    private val history: PlayHistory,
    private val settings: QueueSettings,
    private val genreCache: GenreCache,
    private val discoverService: DiscoverService,
    private val laneHitsService: LaneHitsService,
    private val eraHitsService: EraHitsService,
    private val network: NetworkGate,
    private val origin: QueueOrigin,
    private val contextAnchor: ContextAnchor,
) {

    @Serializable
    private data class DiskPoolTrack(
        val uri: String,
        val name: String,
        val artist: String,
        val year: Int? = null,
        val explicit: Boolean = false,
    )

    @Serializable
    private data class DiskPoolEntry(
        val tracks: List<DiskPoolTrack> = emptyList(),
        val builtAt: Long = 0L,
        val version: Int = 1,
    )

    private data class CachedTracks(val tracks: List<PoolTrack>, val builtAt: Long, val version: Int = 1)

    private val poolDir = File(context.applicationContext.filesDir, "playlist-pools").also { it.mkdirs() }
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val poolCache = HashMap<String, CachedTracks>()
    private val poolRefreshJobs = ConcurrentHashMap<String, Job>()
    private var playlistsCache: List<PlaylistDto> = emptyList()
    private var playlistsCachedAt = 0L
    private val findTrackCache = ConcurrentHashMap<String, DiscoveredTrack?>()
    private val warmScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var rewarmJob: Job? = null
    private var rewarmIdsProvider: (() -> Set<String>)? = null

    suspend fun getMe(): UserDto = api.getMe()

    /** The host's playlists (owned + followed), cached for [POOL_TTL_MS]. */
    suspend fun loadPlaylists(force: Boolean = false): List<PlaylistDto> {
        val fresh = System.currentTimeMillis() - playlistsCachedAt < POOL_TTL_MS
        if (!force && playlistsCache.isNotEmpty() && fresh) return playlistsCache

        val out = ArrayList<PlaylistDto>()
        var offset = 0
        while (true) {
            val page = api.getPlaylists(limit = 50, offset = offset)
            if (page.items.isEmpty()) break
            out.addAll(page.items)
            offset += page.items.size
            if (page.next.isNullOrBlank() || out.size >= 400) break
        }
        val userId = runCatching { getMe().id }.getOrNull()
        playlistsCache = out.filterNot { contextAnchor.isHiddenFromMix(it, userId) }
        playlistsCachedAt = System.currentTimeMillis()
        return playlistsCache
    }

    suspend fun ensureContextPlaylist(): ContextPlaylist {
        val ctx = contextAnchor.ensure()
        playlistsCache = playlistsCache.filter { it.id != ctx.id }
        return ctx
    }

    /** Distinct upcoming tracks that are not the silence context song. */
    fun realUpcomingCount(queue: QueueResponse, silenceUri: String?): Int {
        val silenceId = Sampler.trackId(silenceUri)
        return queue.queue.mapNotNull { Sampler.trackId(it.uri) }
            .distinct()
            .count { it != silenceId }
    }

    /**
     * Build the per-playlist track pool for the selected playlists.
     * Memory + disk cache with stale-while-revalidate (Party Queue pool model):
     * serve last good tracks immediately when past TTL, refresh in the background.
     */
    suspend fun poolFor(selectedIds: Set<String>, force: Boolean = false): List<PlaylistPool> {
        if (selectedIds.isEmpty()) return emptyList()
        val playlists = loadPlaylists()
        val byId = playlists.associateBy { it.id }

        val result = ArrayList<PlaylistPool>()
        for (id in selectedIds) {
            val name = byId[id]?.name ?: id
            val cached = memoryOrDisk(id)
            val now = System.currentTimeMillis()
            val isFresh = cached != null &&
                cached.version == POOL_CACHE_VERSION &&
                now - cached.builtAt < POOL_TTL_MS
            val tracks = when {
                !force && isFresh -> cached!!.tracks
                !force && cached != null && cached.tracks.isNotEmpty() -> {
                    // Stale-while-revalidate: Random keeps working while Spotify refreshes.
                    refreshPoolInBackground(id)
                    cached.tracks
                }
                else -> {
                    val fetched = runCatching { fetchPlaylistTracks(id) }.getOrDefault(emptyList())
                    putPool(id, fetched)
                    fetched
                }
            }
            if (tracks.isNotEmpty()) result.add(PlaylistPool(id, name, tracks))
        }
        return result
    }

    /**
     * Start a proactive rewarm loop (Party Queue style): refresh pools ~1h before TTL.
     * Safe to call multiple times; [selectedIdsProvider] is updated each call.
     */
    fun startPoolRewarmLoop(selectedIdsProvider: () -> Set<String>) {
        rewarmIdsProvider = selectedIdsProvider
        if (rewarmJob != null) return
        rewarmJob = warmScope.launch {
            while (true) {
                delay(POOL_REWARM_CHECK_MS)
                if (!network.hasValidatedInternet()) continue
                val ids = rewarmIdsProvider?.invoke().orEmpty()
                if (ids.isEmpty()) continue
                val now = System.currentTimeMillis()
                for (id in ids) {
                    val cached = memoryOrDisk(id) ?: continue
                    val age = now - cached.builtAt
                    if (age >= POOL_TTL_MS - POOL_REWARM_LEAD_MS) {
                        Log.i(TAG, "proactive rewarm playlist $id (age ${age / 3_600_000}h)")
                        refreshPoolInBackground(id)
                    }
                }
            }
        }
    }

    private fun memoryOrDisk(id: String): CachedTracks? {
        poolCache[id]?.let { return it }
        val fromDisk = loadPoolFromDisk(id) ?: return null
        poolCache[id] = fromDisk
        return fromDisk
    }

    private fun putPool(id: String, tracks: List<PoolTrack>) {
        val entry = CachedTracks(tracks, System.currentTimeMillis(), POOL_CACHE_VERSION)
        poolCache[id] = entry
        persistPool(id, entry)
    }

    private fun refreshPoolInBackground(id: String) {
        val existing = poolRefreshJobs[id]
        if (existing?.isActive == true) return
        poolRefreshJobs[id] = warmScope.launch {
            try {
                val fetched = runCatching { fetchPlaylistTracks(id) }.getOrDefault(emptyList())
                putPool(id, fetched)
                Log.i(TAG, "refreshed pool $id (${fetched.size} tracks)")
            } catch (e: Exception) {
                Log.w(TAG, "pool refresh failed for $id: ${e.message}")
            }
        }
    }

    private fun loadPoolFromDisk(id: String): CachedTracks? {
        val file = poolFile(id)
        if (!file.isFile) return null
        return runCatching {
            val entry = json.decodeFromString(DiskPoolEntry.serializer(), file.readText())
            if (entry.version != POOL_CACHE_VERSION) return null
            CachedTracks(
                tracks = entry.tracks.map {
                    PoolTrack(it.uri, it.name, it.artist, it.year, it.explicit)
                },
                builtAt = entry.builtAt,
                version = entry.version,
            )
        }.getOrNull()
    }

    private fun persistPool(id: String, cached: CachedTracks) {
        runCatching {
            val entry = DiskPoolEntry(
                tracks = cached.tracks.map {
                    DiskPoolTrack(it.uri, it.name, it.artist, it.year, it.explicit)
                },
                builtAt = cached.builtAt,
                version = cached.version,
            )
            poolFile(id).writeText(json.encodeToString(DiskPoolEntry.serializer(), entry))
        }.onFailure { Log.w(TAG, "persist pool $id failed: ${it.message}") }
    }

    private fun poolFile(id: String): File {
        val safe = id.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(poolDir, "$safe.json")
    }

    /** Kick off a background Last.fm genre warm for the selected playlist pool. */
    fun warmGenresAsync(selectedIds: Set<String>) {
        if (!genreCache.isEnabled()) return
        if (!network.hasValidatedInternet()) return
        warmScope.launch {
            val pool = runCatching { poolFor(selectedIds) }.getOrDefault(emptyList())
            val artists = pool.flatMap { pl -> pl.tracks.map { it.artist } }
            genreCache.warmArtists(artists)
        }
    }

    /** True when Spotify Web API / Last.fm / HA enrichment calls are worth attempting. */
    fun isOnline(): Boolean = network.hasValidatedInternet()

    fun genreCounts(selectedIds: Set<String>): Map<String, Int> {
        // Sync over cached pools only — avoid blocking UI on network.
        val pools = selectedIds.mapNotNull { id ->
            val cached = poolCache[id] ?: return@mapNotNull null
            PlaylistPool(id, id, cached.tracks)
        }
        return genreCache.genreCounts(pools)
    }

    fun eligiblePoolSize(selectedIds: Set<String>): Int {
        val pools = selectedIds.mapNotNull { id ->
            val cached = poolCache[id] ?: return@mapNotNull null
            PlaylistPool(id, id, cached.tracks)
        }
        return genreCache.eligiblePoolSize(
            pools,
            settings.enabledGenres.value,
            settings.decade.value,
            settings.filterExplicit.value,
        )
    }

    private suspend fun fetchPlaylistTracks(playlistId: String): List<PoolTrack> {
        val out = ArrayList<PoolTrack>()
        var offset = 0
        while (true) {
            val page = api.getPlaylistTracks(playlistId, limit = 100, offset = offset)
            for (item in page.items) {
                val t = item.track ?: continue
                if (t.isLocal || t.type != "track") continue
                val uri = t.uri ?: continue
                if (!uri.startsWith("spotify:track:")) continue
                out.add(
                    PoolTrack(
                        uri = uri,
                        name = t.name,
                        artist = t.artistName,
                        year = DecadePacks.parseYear(t.album?.releaseDate),
                        explicit = t.explicit,
                    ),
                )
            }
            if (page.next == null || page.items.isEmpty()) break
            offset += page.items.size
        }
        return out
    }

    /** Track IDs already in the queue (currently playing + upcoming), to exclude when sampling. */
    suspend fun currentQueueIds(): Set<String> {
        val q = runCatching { api.getQueue() }.getOrNull() ?: return emptySet()
        val ids = HashSet<String>()
        Sampler.trackId(q.currentlyPlaying?.uri)?.let { ids.add(it) }
        for (t in q.queue) Sampler.trackId(t.uri)?.let { ids.add(it) }
        return ids
    }

    suspend fun upcomingQueue(): QueueResponse = api.getQueue()

    /**
     * Pick [want] fresh random tracks from the selected playlists, applying
     * genre filters, PartyQueue-style relaxation, exact genre-lane flow,
     * Discover mix, and lane-hits top-ups. Throws [NoMatchingGenresException]
     * when a genre filter empties the pool.
     */
    suspend fun sampleFresh(
        selectedIds: Set<String>,
        want: Int,
        rotated: Boolean = false,
    ): SampleBatch {
        if (selectedIds.isEmpty() || want <= 0) {
            return SampleBatch(emptyList(), null, "all", emptyList(), 0)
        }
        val pool = runCatching { poolFor(selectedIds) }.getOrDefault(emptyList())
        if (pool.isEmpty()) {
            return SampleBatch(emptyList(), null, "all", emptyList(), 0)
        }

        warmGenresAsync(selectedIds)

        val online = network.hasValidatedInternet()
        val enabled = if (genreCache.isEnabled()) settings.enabledGenres.value else null
        val decadeId = settings.decade.value
        val filterExplicit = settings.filterExplicit.value
        val genreFiltered = genreCache.filterPools(pool, enabled)
        if (genreFiltered.isEmpty() && enabled != null && enabled != GenreBuckets.ALL_IDS) {
            throw NoMatchingGenresException()
        }
        val filtered = DecadePacks.filterPools(genreFiltered.ifEmpty { pool }, decadeId, filterExplicit)
        if (filtered.isEmpty() && (decadeId != null || filterExplicit ||
                (enabled != null && enabled != GenreBuckets.ALL_IDS))
        ) {
            throw NoMatchingGenresException()
        }
        var workPool = filtered.ifEmpty { pool }
        val mood = GenreBuckets.moodForSelection(enabled)

        val queued = runCatching { currentQueueIds() }.getOrDefault(emptySet())
        val songMemory = settings.songMemory.value
        val recentIds = history.recent(songMemory)
        val artistSeed = history.artistCountsInWindow(settings.artistWindow.value)
        val blocked = history.blockedArtists()
        val libraryIds = allPoolTrackIds(pool)

        // Same-artist showcase: every-N from the current mood/genre/decade pool.
        var showcaseArtistName: String? = null
        val showcaseDue = !settings.kidsLock.value &&
            SameArtistBatch.allow(
                enabled = settings.sameArtistBatchEnabled.value,
                everyN = settings.sameArtistBatchEveryN.value,
            )
        if (showcaseDue) {
            val minTracks = minOf(3, maxOf(2, want))
            val picked = SameArtistBatch.pickShowcaseArtistFromPlaylists(
                playlists = workPool,
                minTracks = minTracks,
                excludeKeys = blocked,
            )
            if (picked != null) {
                val artistPool = SameArtistBatch.filterPlaylistsByPrimaryArtist(workPool, picked.key)
                val n = artistPool.sumOf { it.tracks.size }
                if (n >= 1) {
                    workPool = artistPool
                    showcaseArtistName = picked.name
                }
            }
        }
        val isShowcase = showcaseArtistName != null

        // Discover / lane-hits need network; offline we stay on cached playlist pools.
        // Showcase batches are playlist-only for that artist.
        val similarCount = if (isShowcase || !online) 0 else settings.effectiveSimilarCount()
        val plan = DiscoverMixer.discoveryPlan(want, similarCount)
        val effectiveArtistCap = if (isShowcase) {
            maxOf(settings.artistCap.value, want.coerceAtLeast(1))
        } else {
            settings.artistCap.value
        }

        val bucketsFor: (String) -> List<String> = { artist ->
            genreCache.bucketsForArtistSync(artist.split(",").first().trim())
        }
        val recentBuckets = LinkedHashSet<String>()
        for (e in history.recentEntries(3)) {
            var buckets = bucketsFor(e.artist)
            if (buckets.isEmpty()) buckets = listOf("other")
            recentBuckets.addAll(buckets)
        }

        val poolCounts = HashMap<String, Int>()
        for (pl in workPool) {
            for (t in pl.tracks) {
                for (b in bucketsFor(t.artist).filter { it != "other" }) {
                    if (enabled == null || b in enabled) {
                        poolCounts[b] = (poolCounts[b] ?: 0) + 1
                    }
                }
            }
        }

        val previousLane = settings.genreLane
        // Showcase: no lane hard-filter (pool is already one artist).
        val lane = if (!isShowcase && genreCache.isEnabled()) {
            GenreFlow.pickSetLane(
                enabled = enabled,
                previousLane = previousLane,
                recentLanes = settings.genreLaneHistory,
                salt = System.currentTimeMillis().toInt(),
                poolCounts = poolCounts,
            )
        } else if (isShowcase && genreCache.isEnabled()) {
            val artistBuckets = workPool.firstOrNull()?.tracks?.firstOrNull()?.artist
                ?.let { bucketsFor(it) }.orEmpty()
            GenreFlow.dominantBucket(artistBuckets.ifEmpty { listOf("other") }, enabled)
                .takeIf { it != "other" }
        } else null
        val flowState = if (!isShowcase && lane != null) {
            FlowState(
                lane = lane,
                previousLane = previousLane,
                bridgeLeft = GenreFlow.bridgeSlotCount(plan.playlistWant),
            )
        } else null

        val lastPlayingArtist = runCatching {
            api.getQueue().currentlyPlaying?.artistName
        }.getOrNull()

        val firstPick = Sampler.pickWithRelaxation(
            playlists = workPool,
            baseExclude = queued,
            want = plan.playlistWant,
            recentIds = recentIds,
            artistSeed = artistSeed,
            artistCap = effectiveArtistCap,
            strictFill = settings.strictFill.value,
            blockedArtists = blocked,
            recentBuckets = recentBuckets,
            bucketsFor = bucketsFor,
            lastArtist = lastPlayingArtist,
            flowState = flowState,
        )
        var playlistUris = firstPick.uris.toMutableList()
        val laneHitTracks = ArrayList<DiscoveredTrack>()
        val eraHitTracks = ArrayList<DiscoveredTrack>()

        // Outside-library fills (lane / era / Discover) share a wall-clock budget so
        // Random can return quickly; playlist picks already cover most of the batch.
        val outsideStarted = System.currentTimeMillis()
        fun outsideRemainingMs(): Long =
            (OUTSIDE_SLOT_BUDGET_MS - (System.currentTimeMillis() - outsideStarted)).coerceAtLeast(0L)

        suspend fun <T> withOutsideBudget(block: suspend () -> T): T? {
            val remaining = outsideRemainingMs()
            if (remaining <= 0L) return null
            return withTimeoutOrNull(remaining) { block() }
        }

        // Thin exact-lane playlist pools → Last.fm / Spotify lane chart top-ups.
        var playlistShortfall = (plan.playlistWant - playlistUris.size).coerceAtLeast(0)
        if (!isShowcase && online && playlistShortfall > 0 && lane != null && laneHitsService.isAvailable()) {
            val exclude = libraryIds + queued + recentIds +
                playlistUris.mapNotNull { Sampler.trackId(it) }.toSet()
            val hits = withOutsideBudget {
                runCatching {
                    laneHitsService.getLaneHits(
                        lane = lane,
                        count = playlistShortfall,
                        excludeIds = exclude,
                        enabledGenres = enabled,
                        artistCap = effectiveArtistCap,
                        artistSeedCounts = artistSeed,
                        blockedArtists = blocked,
                        lastArtist = playlistUris.lastOrNull()?.let { findInPools(workPool, it)?.artist }
                            ?: lastPlayingArtist,
                        decadeId = decadeId,
                        filterExplicit = filterExplicit,
                    )
                }.getOrDefault(emptyList())
            }.orEmpty()
            for (h in hits) {
                playlistUris.add(h.uri)
                laneHitTracks.add(h)
            }
        }

        playlistShortfall = (plan.playlistWant - playlistUris.size).coerceAtLeast(0)
        if (!isShowcase && online && playlistShortfall > 0 && decadeId != null && eraHitsService.isAvailable()) {
            val exclude = libraryIds + queued + recentIds +
                playlistUris.mapNotNull { Sampler.trackId(it) }.toSet()
            val hits = withOutsideBudget {
                runCatching {
                    eraHitsService.getEraHits(
                        decadeId = decadeId,
                        count = playlistShortfall,
                        excludeIds = exclude,
                        enabledGenres = enabled,
                        artistCap = effectiveArtistCap,
                        artistSeedCounts = artistSeed,
                        blockedArtists = blocked,
                        lastArtist = playlistUris.lastOrNull()?.let { findInPools(workPool, it)?.artist }
                            ?: lastPlayingArtist,
                        preferLane = lane,
                        filterExplicit = filterExplicit,
                    )
                }.getOrDefault(emptyList())
            }.orEmpty()
            for (h in hits) {
                playlistUris.add(h.uri)
                eraHitTracks.add(h)
            }
        }

        val discoveries = if (plan.similarWant > 0 && outsideRemainingMs() > 0L) {
            val seeds = workPool.flatMap { pl ->
                pl.tracks.map { DiscoverySeed(it.artist, it.name) }
            }.shuffled().take(40)
            val exclude = libraryIds + queued + recentIds +
                playlistUris.mapNotNull { Sampler.trackId(it) }.toSet()
            val lastArtist = playlistUris.lastOrNull()?.let { findInPools(workPool, it)?.artist }
                ?: lastPlayingArtist
            withOutsideBudget {
                runCatching {
                    discoverService.getSimilarUris(
                        seeds = seeds,
                        count = plan.similarWant,
                        excludeIds = exclude,
                        enabledGenres = enabled,
                        lastArtist = lastArtist,
                        artistCap = effectiveArtistCap,
                        artistSeedCounts = artistSeed,
                        blockedArtists = blocked,
                        preferLane = lane,
                        decadeId = decadeId,
                        filterExplicit = filterExplicit,
                    )
                }.getOrDefault(emptyList())
            }.orEmpty()
        } else {
            emptyList()
        }

        val shortfall = (plan.similarWant - discoveries.size).coerceAtLeast(0)
        if (shortfall > 0) {
            val already = (playlistUris + discoveries.map { it.uri })
                .mapNotNull { Sampler.trackId(it) }.toSet()
            val fill = Sampler.pickWithRelaxation(
                playlists = workPool,
                baseExclude = queued + already,
                want = shortfall,
                recentIds = recentIds,
                artistSeed = history.artistCountsInWindow(settings.artistWindow.value),
                artistCap = effectiveArtistCap,
                strictFill = settings.strictFill.value,
                blockedArtists = blocked,
                recentBuckets = recentBuckets,
                bucketsFor = bucketsFor,
                lastArtist = playlistUris.lastOrNull()?.let { findInPools(workPool, it)?.artist },
                flowState = flowState,
            )
            playlistUris.addAll(fill.uris)
        }

        val playlistItems = playlistUris.map { uri ->
            val track = findInPools(workPool, uri)
            MixItem(uri = uri, artist = track?.artist ?: "", discovered = false)
        }
        val discoveryItems = discoveries.map {
            MixItem(uri = it.uri, artist = it.artist, discovered = true)
        }

        val mixed = DiscoverMixer.mixPlaylistAndDiscovery(playlistItems, discoveryItems)
        val uris = mixed.map { it.uri }.distinct().take(want)

        if (lane != null) settings.recordGenreLane(lane)

        val discoverByUri = discoveries.associateBy { it.uri }
        val laneByUri = laneHitTracks.associateBy { it.uri }
        val eraByUri = eraHitTracks.associateBy { it.uri }
        val tracks = uris.mapNotNull { uri ->
            val id = Sampler.trackId(uri) ?: return@mapNotNull null
            val poolTrack = findInPools(workPool, uri)
            val discover = discoverByUri[uri]
            val laneHit = laneByUri[uri]
            val eraHit = eraByUri[uri]
            val originKind = when {
                discover != null -> TrackOrigin.Discover
                laneHit != null -> TrackOrigin.Lane
                eraHit != null -> TrackOrigin.Era
                else -> TrackOrigin.Playlist
            }
            val outside = discover ?: laneHit ?: eraHit
            SampleTrack(
                uri = uri,
                id = id,
                name = poolTrack?.name ?: outside?.name.orEmpty(),
                artist = poolTrack?.artist ?: outside?.artist.orEmpty(),
                discovered = discover != null,
                fromOutsidePool = outside != null,
                origin = originKind,
                year = poolTrack?.year ?: outside?.year,
            )
        }
        for (t in tracks) {
            origin.mark(listOf(t.id), t.origin, t.year, decadeId)
        }
        val entries = tracks.map {
            HistoryEntry(id = it.id, artist = it.artist, name = it.name)
        }
        history.record(entries)
        history.tickArtistCooldowns(uris.size)
        SameArtistBatch.noteSetBuilt(wasShowcase = isShowcase && uris.isNotEmpty())
        return SampleBatch(
            uris = uris,
            lane = lane,
            mood = mood,
            tracks = tracks,
            discoveryCount = tracks.count { it.discovered },
            decade = decadeId,
            rotated = rotated,
            showcaseArtist = showcaseArtistName.takeIf { isShowcase && uris.isNotEmpty() },
        )
    }

    suspend fun searchTracks(query: String, limit: Int = 50, offset: Int = 0): List<DiscoveredTrack> {
        val page = api.search(q = query, type = "track", limit = limit, offset = offset)
        return page.tracks?.items.orEmpty().mapNotNull { t ->
            val uri = t.uri ?: return@mapNotNull null
            val id = t.id ?: Sampler.trackId(uri) ?: return@mapNotNull null
            DiscoveredTrack(
                uri = uri,
                id = id,
                name = t.name,
                artist = t.artistName,
                year = DecadePacks.parseYear(t.album?.releaseDate),
                explicit = t.explicit,
            )
        }
    }

    /** Record a skipped track (Next button) so that artist cools down briefly. */
    fun recordSkip(uri: String?, artist: String?, name: String?) {
        val id = Sampler.trackId(uri) ?: return
        history.recordSkip(
            HistoryEntry(id = id, artist = artist.orEmpty(), name = name.orEmpty()),
        )
    }

    private fun allPoolTrackIds(pools: List<PlaylistPool>): Set<String> {
        val ids = HashSet<String>()
        for (pl in pools) {
            for (t in pl.tracks) Sampler.trackId(t.uri)?.let { ids.add(it) }
        }
        return ids
    }

    private fun findInPools(pools: List<PlaylistPool>, uri: String): PoolTrack? {
        for (pl in pools) {
            for (t in pl.tracks) if (t.uri == uri) return t
        }
        return null
    }

    /** Resolve a Last.fm artist/title pair to a Spotify track (cached). */
    suspend fun findTrackUri(artist: String, title: String): DiscoveredTrack? {
        val a = artist.trim()
        val t = title.trim()
        if (a.isEmpty() || t.isEmpty()) return null
        val cacheKey = "${a.lowercase()}|||${t.lowercase()}"
        if (findTrackCache.containsKey(cacheKey)) return findTrackCache[cacheKey]

        var result: DiscoveredTrack? = null
        var cacheable = false
        try {
            val page = api.search(q = "track:$t artist:$a", type = "track", limit = 5)
            val items = page.tracks?.items.orEmpty()
            val wantA = normalizeLoose(a)
            val wantT = normalizeLoose(t)
            val match = items.firstOrNull { it ->
                val gotT = normalizeLoose(it.name)
                val gotA = it.artists.map { normalizeLoose(it.name) }
                val titleOk = gotT == wantT || gotT.contains(wantT) || wantT.contains(gotT)
                val artistOk = gotA.any { x -> x == wantA || x.contains(wantA) || wantA.contains(x) }
                titleOk && artistOk
            }
            if (match != null && match.uri != null) {
                val id = match.id ?: Sampler.trackId(match.uri)
                if (id != null) {
                    result = DiscoveredTrack(
                        uri = match.uri,
                        id = id,
                        name = match.name,
                        artist = match.artistName,
                        year = DecadePacks.parseYear(match.album?.releaseDate),
                        explicit = match.explicit,
                    )
                }
            }
            cacheable = true // hit or confirmed miss
        } catch (_: Exception) {
            cacheable = false
        }
        if (cacheable) findTrackCache[cacheKey] = result
        return result
    }

    private fun normalizeLoose(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    /**
     * Add tracks to the Spotify queue one at a time (the API has no bulk add),
     * honoring 429 rate limits via Retry-After. Returns how many were added.
     * Throws [NoActiveDeviceException] when there is no active device (404).
     */
    suspend fun addToQueue(uris: List<String>, onProgress: (added: Int, total: Int) -> Unit = { _, _ -> }): Int {
        var added = 0
        for (uri in uris) {
            var attempts = 0
            while (true) {
                val response = api.addToQueue(uri)
                when {
                    response.isSuccessful -> {
                        added++
                        onProgress(added, uris.size)
                        break
                    }
                    response.code() == 429 -> {
                        val retryAfter = response.headers()["Retry-After"]?.toLongOrNull() ?: 1L
                        delay((retryAfter.coerceAtLeast(1L)) * 1000L)
                    }
                    response.code() == 404 -> throw NoActiveDeviceException()
                    else -> {
                        attempts++
                        if (attempts >= 3) break
                        delay(500L)
                    }
                }
            }
        }
        return added
    }

    suspend fun saveTracks(ids: List<String>): Result<Int> {
        val clean = ids.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (clean.isEmpty()) return Result.success(0)
        return try {
            val response = api.saveTracks(clean.joinToString(","))
            if (response.isSuccessful) Result.success(clean.size)
            else Result.failure(IllegalStateException("Save failed (${response.code()})"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        private const val TAG = "SpotifyRepo"
        /** Match Party Queue: 24h pool with stale-while-revalidate. */
        const val POOL_TTL_MS = 24 * 60 * 60_000L
        /** Refresh when this close to TTL expiry. */
        private const val POOL_REWARM_LEAD_MS = 60 * 60_000L
        private const val POOL_REWARM_CHECK_MS = 30 * 60_000L
        const val POOL_CACHE_VERSION = 2
        /** Cap Discover / lane / era network work so playlist picks return quickly. */
        const val OUTSIDE_SLOT_BUDGET_MS = 5_500L
    }
}
