package com.swinefeld.partyplayer.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.swinefeld.partyplayer.ServiceLocator
import com.swinefeld.partyplayer.data.LyricsResult
import com.swinefeld.partyplayer.data.NeedsReauthException
import com.swinefeld.partyplayer.data.NoActiveDeviceException
import com.swinefeld.partyplayer.data.NoMatchingGenresException
import com.swinefeld.partyplayer.data.PlaylistDto
import com.swinefeld.partyplayer.data.QueueResponse
import com.swinefeld.partyplayer.queue.ContextPlaylist
import com.swinefeld.partyplayer.queue.NeverEndingService
import com.swinefeld.partyplayer.queue.OriginInfo
import com.swinefeld.partyplayer.queue.RefillGate
import com.swinefeld.partyplayer.queue.Sampler
import com.swinefeld.partyplayer.queue.TrackOrigin
import com.swinefeld.partyplayer.queue.genres.DecadePacks
import com.swinefeld.partyplayer.queue.genres.GenreFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlaylistUi(
    val id: String,
    val name: String,
    val imageUrl: String?,
    val trackCount: Int,
    val owner: String,
)

data class AddProgress(val added: Int, val total: Int, val running: Boolean)

/** One row in the Queue → Memory browser. */
data class MemoryRow(
    val id: String,
    val title: String,
    val artist: String,
    val originLabel: String?,
    val eraLabel: String?,
    val skipped: Boolean,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = ServiceLocator.repository
    private val settings = ServiceLocator.settings
    private val remote = ServiceLocator.remote
    private val lastFm = ServiceLocator.lastFmClient
    private val ha = ServiceLocator.homeAssistant
    private val dj = ServiceLocator.djAnnounce

    val loggedIn: StateFlow<Boolean> = ServiceLocator.session.loggedIn
    val remoteConnected: StateFlow<Boolean> = remote.connected
    val nowPlaying = remote.nowPlaying
    val albumArt = remote.albumArt
    val selectedIds: StateFlow<Set<String>> = settings.selectedPlaylistIds
    val neverEnding: StateFlow<Boolean> = settings.neverEndingEnabled
    val enabledGenres: StateFlow<Set<String>?> = settings.enabledGenres
    val discoverEnabled: StateFlow<Boolean> = settings.discoverEnabled
    val similarCount: StateFlow<Int> = settings.similarCount
    val lastFmApiKey: StateFlow<String> = settings.lastFmApiKey
    val songMemory: StateFlow<Int> = settings.songMemory
    val artistWindow: StateFlow<Int> = settings.artistWindow
    val artistCap: StateFlow<Int> = settings.artistCap
    val strictFill: StateFlow<Boolean> = settings.strictFill
    val genreLane: StateFlow<String?> = settings.genreLaneFlow
    val djAnnounceEnabled: StateFlow<Boolean> = settings.djAnnounceEnabled
    val haUrl: StateFlow<String> = settings.haUrl
    val haToken: StateFlow<String> = settings.haToken
    val djTtsProvider: StateFlow<String> = settings.djTtsProvider
    val djTtsVoice: StateFlow<String> = settings.djTtsVoice
    val djOfflineAndroidTts: StateFlow<Boolean> = settings.djOfflineAndroidTts
    val djName: StateFlow<String> = settings.djName
    val djCatchphrase: StateFlow<String> = settings.djCatchphrase
    val djAnnounceMaxWords: StateFlow<Int> = settings.djAnnounceMaxWords
    val djBanList: StateFlow<String> = settings.djBanList
    val djPronunciations: StateFlow<String> = settings.djPronunciations
    val decade: StateFlow<String?> = settings.decade
    val randomMoodEnabled: StateFlow<Boolean> = settings.randomMoodEnabled
    val randomDecadeEnabled: StateFlow<Boolean> = settings.randomDecadeEnabled
    val filterExplicit: StateFlow<Boolean> = settings.filterExplicit
    val kidsLock: StateFlow<Boolean> = settings.kidsLock
    val sameArtistBatchEnabled: StateFlow<Boolean> = settings.sameArtistBatchEnabled
    val sameArtistBatchEveryN: StateFlow<Int> = settings.sameArtistBatchEveryN
    val djAnnouncing: StateFlow<Boolean> = dj.announcing
    val isOnline: Boolean get() = ServiceLocator.networkGate.hasValidatedInternet()

    private val _randomMoodEvery = MutableStateFlow(settings.randomMoodEverySets)
    val randomMoodEvery: StateFlow<Int> = _randomMoodEvery.asStateFlow()
    private val _randomDecadeEvery = MutableStateFlow(settings.randomDecadeEverySets)
    val randomDecadeEvery: StateFlow<Int> = _randomDecadeEvery.asStateFlow()
    private val _randomMoodPool = MutableStateFlow(settings.randomMoodPool)
    val randomMoodPool: StateFlow<List<String>> = _randomMoodPool.asStateFlow()
    private val _randomDecadePool = MutableStateFlow(settings.randomDecadePool)
    val randomDecadePool: StateFlow<List<String>> = _randomDecadePool.asStateFlow()

    val mixLine: StateFlow<String> = combine(enabledGenres, decade, genreLane) { _, _, lane ->
        settings.mixLine(lane)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), settings.mixLine(settings.genreLane))

    private val _playlists = MutableStateFlow<List<PlaylistUi>>(emptyList())
    val playlists: StateFlow<List<PlaylistUi>> = _playlists.asStateFlow()

    private val _playlistsLoading = MutableStateFlow(false)
    val playlistsLoading: StateFlow<Boolean> = _playlistsLoading.asStateFlow()

    private val _queue = MutableStateFlow<QueueResponse?>(null)
    val queue: StateFlow<QueueResponse?> = _queue.asStateFlow()

    private val _queueLoading = MutableStateFlow(false)
    val queueLoading: StateFlow<Boolean> = _queueLoading.asStateFlow()

    private val _memoryEntries = MutableStateFlow<List<MemoryRow>>(emptyList())
    val memoryEntries: StateFlow<List<MemoryRow>> = _memoryEntries.asStateFlow()

    private val _addProgress = MutableStateFlow(AddProgress(0, 0, false))
    val addProgress: StateFlow<AddProgress> = _addProgress.asStateFlow()

    private val _clearingQueue = MutableStateFlow(false)
    val clearingQueue: StateFlow<Boolean> = _clearingQueue.asStateFlow()

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    private val _genreCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val genreCounts: StateFlow<Map<String, Int>> = _genreCounts.asStateFlow()

    private val _eligiblePool = MutableStateFlow(0)
    val eligiblePool: StateFlow<Int> = _eligiblePool.asStateFlow()

    private val _lastFmTesting = MutableStateFlow(false)
    val lastFmTesting: StateFlow<Boolean> = _lastFmTesting.asStateFlow()

    private val _haTesting = MutableStateFlow(false)
    val haTesting: StateFlow<Boolean> = _haTesting.asStateFlow()

    private val _djPreviewing = MutableStateFlow(false)
    val djPreviewing: StateFlow<Boolean> = _djPreviewing.asStateFlow()

    /** Shown inside the Settings dialog (snackbars sit behind the modal). */
    private val _settingsMessage = MutableStateFlow<String?>(null)
    val settingsMessage: StateFlow<String?> = _settingsMessage.asStateFlow()

    fun clearSettingsMessage() { _settingsMessage.value = null }

    /** Display genre for the currently playing artist (Last.fm cache). */
    private val _nowPlayingGenre = MutableStateFlow<String?>(null)
    val nowPlayingGenre: StateFlow<String?> = _nowPlayingGenre.asStateFlow()

    /** Origin label when PartyPlayer queued the current track. */
    private val _nowPlayingFrom = MutableStateFlow<String?>(null)
    val nowPlayingFrom: StateFlow<String?> = _nowPlayingFrom.asStateFlow()

    private val _nowPlayingDecade = MutableStateFlow<String?>(null)
    val nowPlayingDecade: StateFlow<String?> = _nowPlayingDecade.asStateFlow()

    private val _nowPlayingYear = MutableStateFlow<String?>(null)
    val nowPlayingYear: StateFlow<String?> = _nowPlayingYear.asStateFlow()

    private val _canSaveFind = MutableStateFlow(false)
    val canSaveFind: StateFlow<Boolean> = _canSaveFind.asStateFlow()

    private val _lyricsExpanded = MutableStateFlow(false)
    val lyricsExpanded: StateFlow<Boolean> = _lyricsExpanded.asStateFlow()

    private val _lyricsText = MutableStateFlow<String?>(null)
    val lyricsText: StateFlow<String?> = _lyricsText.asStateFlow()

    private val _lyricsLoading = MutableStateFlow(false)
    val lyricsLoading: StateFlow<Boolean> = _lyricsLoading.asStateFlow()

    private val _lyricsMessage = MutableStateFlow<String?>(null)
    val lyricsMessage: StateFlow<String?> = _lyricsMessage.asStateFlow()

    private var lyricsJob: kotlinx.coroutines.Job? = null
    private var lyricsForUri: String? = null

    init {
        dj.start()
        repo.startPoolRewarmLoop { selectedIds.value }
        viewModelScope.launch {
            nowPlaying
                .map { it?.uri.orEmpty() to ((it?.artist.orEmpty()) to (it?.title.orEmpty())) }
                .distinctUntilChanged()
                .collect { (uri, meta) ->
                    if (uri != lyricsForUri) {
                        lyricsForUri = uri
                        lyricsJob?.cancel()
                        _lyricsLoading.value = false
                        _lyricsText.value = null
                        _lyricsMessage.value = null
                        if (_lyricsExpanded.value && uri.isNotBlank()) {
                            loadLyrics(meta.first, meta.second, uri)
                        }
                    }
                }
        }
        viewModelScope.launch {
            nowPlaying
                .map { it?.artist?.trim().orEmpty() }
                .distinctUntilChanged()
                .collect { artist ->
                    _nowPlayingGenre.value = genreLabelForArtist(artist)
                }
        }
        viewModelScope.launch {
            nowPlaying
                .map { Sampler.trackId(it?.uri) }
                .distinctUntilChanged()
                .collect { id ->
                    val info = ServiceLocator.queueOrigin.infoOf(id)
                    _nowPlayingFrom.value = info?.label
                    _nowPlayingDecade.value = DecadePacks.labelFor(info?.decadeId)
                    _nowPlayingYear.value = info?.year?.toString()
                    _canSaveFind.value = info?.origin in setOf(
                        TrackOrigin.Discover, TrackOrigin.Lane, TrackOrigin.Era,
                    )
                }
        }
    }

    private suspend fun genreLabelForArtist(artist: String): String? {
        if (artist.isBlank()) return null
        var buckets = ServiceLocator.genreCache.bucketsForArtist(artist)
        if (buckets.isEmpty()) buckets = listOf("other")
        val id = GenreFlow.dominantBucket(buckets)
        val label = GenreFlow.labelFor(id)
        return label.takeIf { it.isNotBlank() && it != "—" }
    }

    fun clearStatus() { _status.value = null }

    fun connectRemote(context: Context) {
        if (remoteConnected.value) return
        if (!remote.isSpotifyInstalled()) {
            _status.value = "Spotify app is not installed."
            return
        }
        remote.connect(context, showAuthView = true) { ok, err ->
            if (!ok) _status.value = "Spotify connect failed: ${err ?: "unknown"}"
            else dj.start()
        }
    }

    fun loadPlaylists(force: Boolean = false) {
        if (_playlistsLoading.value) return
        _playlistsLoading.value = true
        viewModelScope.launch {
            try {
                val items = repo.loadPlaylists(force).map { it.toUi() }
                _playlists.value = items
            } catch (e: Exception) {
                _status.value = "Couldn't load playlists: ${e.message}"
            } finally {
                _playlistsLoading.value = false
            }
            // Prefetch pools in the background so the playlist list appears immediately.
            val ids = selectedIds.value
            if (ids.isNotEmpty()) {
                launch {
                    runCatching { repo.poolFor(ids, force = false) }
                    repo.warmGenresAsync(ids)
                    refreshPoolHints()
                }
            }
        }
    }

    fun refreshPoolHints() {
        viewModelScope.launch {
            val ids = selectedIds.value
            _genreCounts.value = repo.genreCounts(ids)
            _eligiblePool.value = repo.eligiblePoolSize(ids)
        }
    }

    fun toggleSelected(id: String) {
        settings.toggleSelected(id)
        viewModelScope.launch {
            delay(50)
            refreshPoolHints()
            repo.warmGenresAsync(selectedIds.value)
        }
    }

    fun selectAll() {
        settings.setSelected(_playlists.value.map { it.id }.toSet())
        refreshPoolHints()
    }

    fun clearSelection() {
        settings.setSelected(emptySet())
        refreshPoolHints()
    }

    fun applyDefaultSelection() {
        settings.applyDefaults()
        refreshPoolHints()
        repo.warmGenresAsync(selectedIds.value)
    }

    fun applyMood(name: String) {
        settings.applyMoodPreset(name)
        refreshPoolHints()
    }

    fun toggleGenre(id: String) {
        settings.toggleGenre(id)
        refreshPoolHints()
    }

    fun toggleDecade(id: String) {
        settings.toggleDecade(id)
        refreshPoolHints()
    }

    fun setRandomMoodEnabled(enabled: Boolean) = settings.setRandomMoodEnabled(enabled)
    fun setRandomDecadeEnabled(enabled: Boolean) = settings.setRandomDecadeEnabled(enabled)
    fun setFilterExplicit(enabled: Boolean) {
        settings.setFilterExplicit(enabled)
        refreshPoolHints()
    }
    fun setKidsLock(enabled: Boolean) {
        settings.setKidsLock(enabled)
        refreshPoolHints()
    }
    fun setSameArtistBatchEnabled(enabled: Boolean) = settings.setSameArtistBatchEnabled(enabled)
    fun setSameArtistBatchEveryN(n: Int) = settings.setSameArtistBatchEveryN(n)
    fun setDjName(name: String) = settings.setDjName(name)
    fun setDjCatchphrase(value: String) = settings.setDjCatchphrase(value)
    fun setDjAnnounceMaxWords(value: Int) = settings.setDjAnnounceMaxWords(value)
    fun setDjBanList(value: String) = settings.setDjBanList(value)
    fun setDjPronunciations(value: String) = settings.setDjPronunciations(value)
    fun setRandomMoodEvery(n: Int) {
        settings.randomMoodEverySets = n
        _randomMoodEvery.value = settings.randomMoodEverySets
    }
    fun setRandomDecadeEvery(n: Int) {
        settings.randomDecadeEverySets = n
        _randomDecadeEvery.value = settings.randomDecadeEverySets
    }
    fun setRandomMoodPool(ids: List<String>) {
        settings.randomMoodPool = ids
        _randomMoodPool.value = settings.randomMoodPool
    }
    fun setRandomDecadePool(ids: List<String>) {
        settings.randomDecadePool = ids
        _randomDecadePool.value = settings.randomDecadePool
    }

    fun originInfo(id: String?): OriginInfo? = ServiceLocator.queueOrigin.infoOf(id)

    fun refreshMemory() {
        val rows = ServiceLocator.playHistory.recentEntriesNewestFirst(100).map { e ->
            val info = ServiceLocator.queueOrigin.infoOf(e.id)
            MemoryRow(
                id = e.id,
                title = e.name.ifBlank { "Unknown track" },
                artist = e.artist.ifBlank { "Unknown artist" },
                originLabel = info?.label,
                eraLabel = DecadePacks.labelFor(info?.decadeId) ?: info?.year?.toString(),
                skipped = e.skipped,
            )
        }
        _memoryEntries.value = rows
    }

    fun setLyricsExpanded(expanded: Boolean) {
        _lyricsExpanded.value = expanded
        if (!expanded) return
        val np = nowPlaying.value ?: return
        if (!np.hasTrack) return
        if (_lyricsText.value != null || _lyricsLoading.value) return
        loadLyrics(np.artist.orEmpty(), np.title.orEmpty(), np.uri.orEmpty())
    }

    private fun loadLyrics(artist: String, title: String, uri: String) {
        lyricsJob?.cancel()
        if (uri.isBlank() || artist.isBlank() || title.isBlank()) {
            _lyricsText.value = null
            _lyricsMessage.value = "No lyrics found"
            _lyricsLoading.value = false
            return
        }
        _lyricsLoading.value = true
        _lyricsMessage.value = null
        lyricsJob = viewModelScope.launch {
            when (val result = ServiceLocator.lyricsClient.lookup(artist, title)) {
                is LyricsResult.Found -> {
                    _lyricsText.value = result.text
                    _lyricsMessage.value = null
                }
                is LyricsResult.Missing -> {
                    _lyricsText.value = null
                    _lyricsMessage.value = "No lyrics found"
                }
                is LyricsResult.Error -> {
                    _lyricsText.value = null
                    _lyricsMessage.value = result.message
                }
            }
            _lyricsLoading.value = false
        }
    }

    fun startListening() {
        setNeverEnding(true)
        addRandom(settings.setSize.coerceAtLeast(1), reanchor = true)
    }

    fun saveCurrentFind() {
        val id = Sampler.trackId(nowPlaying.value?.uri) ?: return
        viewModelScope.launch {
            repo.saveTracks(listOf(id))
                .onSuccess { _status.value = "Saved to Liked Songs" }
                .onFailure { _status.value = it.message ?: "Could not save track" }
        }
    }

    fun setDiscoverEnabled(enabled: Boolean) = settings.setDiscoverEnabled(enabled)

    fun setSimilarCount(count: Int) = settings.setSimilarCount(count)

    fun setSongMemory(value: Int) = settings.setSongMemory(value)
    fun setArtistWindow(value: Int) = settings.setArtistWindow(value)
    fun setArtistCap(value: Int) = settings.setArtistCap(value)
    fun setStrictFill(enabled: Boolean) = settings.setStrictFill(enabled)

    fun setLastFmApiKey(key: String) {
        settings.setLastFmApiKey(key)
        if (key.isNotBlank()) {
            repo.warmGenresAsync(selectedIds.value)
        }
        refreshPoolHints()
    }

    fun clearLastFmApiKey() {
        settings.clearLastFmApiKey()
        refreshPoolHints()
    }

    fun testLastFmKey() {
        if (_lastFmTesting.value) return
        viewModelScope.launch {
            _lastFmTesting.value = true
            _settingsMessage.value = "Testing Last.fm…"
            try {
                lastFm.testConnection()
                    .onSuccess { _settingsMessage.value = it }
                    .onFailure { _settingsMessage.value = it.message ?: "Last.fm test failed" }
            } finally {
                _lastFmTesting.value = false
            }
        }
    }

    fun setDjAnnounceEnabled(enabled: Boolean) = settings.setDjAnnounceEnabled(enabled)
    fun setHaUrl(url: String) = settings.setHaUrl(url)
    fun setHaToken(token: String) = settings.setHaToken(token)
    fun clearHaToken() = settings.clearHaToken()
    fun setDjTtsProvider(provider: String) = settings.setDjTtsProvider(provider)
    fun setDjTtsVoice(voice: String) = settings.setDjTtsVoice(voice)
    fun setDjOfflineAndroidTts(enabled: Boolean) = settings.setDjOfflineAndroidTts(enabled)

    fun testHaConnection() {
        if (_haTesting.value) return
        viewModelScope.launch {
            _haTesting.value = true
            _settingsMessage.value = "Testing Home Assistant…"
            try {
                ha.testConnection()
                    .onSuccess { _settingsMessage.value = "Home Assistant: $it" }
                    .onFailure { _settingsMessage.value = it.message ?: "Home Assistant test failed" }
            } finally {
                _haTesting.value = false
            }
        }
    }

    fun previewDjAnnounce() {
        if (_djPreviewing.value) return
        viewModelScope.launch {
            _djPreviewing.value = true
            _settingsMessage.value = "Playing DJ preview…"
            try {
                dj.preview()
                    .onSuccess { _settingsMessage.value = it }
                    .onFailure { _settingsMessage.value = it.message ?: "DJ preview failed" }
            } finally {
                _djPreviewing.value = false
            }
        }
    }

    fun addRandom(count: Int) = addRandom(count, reanchor = false)

    fun addRandom(count: Int, reanchor: Boolean) {
        if (_addProgress.value.running) return
        if (!RefillGate.tryBegin()) {
            _status.value = "Already adding songs — try again in a moment."
            return
        }
        viewModelScope.launch {
            val ids = selectedIds.value
            if (ids.isEmpty()) {
                _status.value = "Pick at least one playlist first."
                RefillGate.end()
                return@launch
            }
            _addProgress.value = AddProgress(0, count, true)
            try {
                if (!ServiceLocator.networkGate.hasValidatedInternet()) {
                    _status.value =
                        "You're offline. Spotify can't add tracks without network — " +
                        "download playlists and top up the queue before boarding."
                    return@launch
                }
                val batch = repo.sampleFresh(ids, count)
                val uris = batch.uris
                if (uris.isEmpty()) {
                    _status.value = "No tracks available in the selected playlists."
                    return@launch
                }

                val np = nowPlaying.value
                val nothingPlaying = remoteConnected.value && (np == null || !np.hasTrack)
                val onAnchor = isOnContextPlaylist(np)
                if (reanchor || nothingPlaying || !onAnchor) {
                    // Play X - Party Player (one silence track) first so Spotify
                    // does not attach an album/playlist context that never empties.
                    var added = 0
                    dj.announceSessionStartOverlapped(batch) {
                        added = playFromAnchor(uris) { a, t ->
                            _addProgress.value = AddProgress(a, t, true)
                        }
                    }
                    _status.value = "Now playing - added $added songs"
                } else {
                    val added = repo.addToQueue(uris) { a, t ->
                        _addProgress.value = AddProgress(a, t, true)
                    }
                    dj.scheduleAfterRefill(batch)
                    _status.value = "Added $added songs"
                }
                refreshQueue()
                refreshMemory()
                refreshPoolHints()
            } catch (e: NeedsReauthException) {
                _status.value = e.message
            } catch (e: NoMatchingGenresException) {
                _status.value = e.message
            } catch (e: NoActiveDeviceException) {
                _status.value = "No active device. Open Spotify and play any song first, then try again."
            } catch (e: Exception) {
                _status.value = "Add failed: ${e.message}"
            } finally {
                _addProgress.value = AddProgress(0, 0, false)
                RefillGate.end()
            }
        }
    }

    /**
     * Spotify has no remove-from-queue API. We switch playback to the one-song
     * X - Party Player playlist (dead-end context), skip leftover user-queued
     * tracks, then pause. GET /queue's raw 20-item window is ignored — only
     * distinct non-silence tracks count as still queued.
     */
    fun clearQueue() {
        if (_clearingQueue.value) return
        if (!remoteConnected.value) {
            _status.value = "Connect to Spotify first."
            return
        }
        viewModelScope.launch {
            _clearingQueue.value = true
            RefillGate.beginClearPause()
            try {
                val wasNeverEnding = neverEnding.value
                if (wasNeverEnding) setNeverEnding(false)
                dj.cancelPending()

                var waited = 0
                while (RefillGate.isBusy() && waited < CLEAR_WAIT_REFILL_MS) {
                    delay(200)
                    waited += 200
                }

                val ctx = repo.ensureContextPlaylist()
                remote.setShuffle(false)
                remote.setRepeatOff()
                remote.play(ctx.uri)
                delay(ANCHOR_SETTLE_MS)
                remote.pause()

                var skips = 0
                var lastUri = nowPlaying.value?.uri
                while (skips < MAX_CLEAR_SKIPS) {
                    val q = runCatching { repo.upcomingQueue() }.getOrNull()
                    val real = q?.let { repo.realUpcomingCount(it, ctx.silenceUri) } ?: 0
                    val currentIsReal = q != null && isRealTrack(q.currentlyPlaying?.uri, ctx.silenceUri)
                    if (real <= 0 && !currentIsReal) break
                    remote.next()
                    delay(CLEAR_SKIP_DELAY_MS)
                    skips++
                    val nowUri = nowPlaying.value?.uri
                    if (nowUri == lastUri && real <= 0) break
                    lastUri = nowUri
                }
                remote.pause()
                delay(400)
                refreshQueue()
                val left = runCatching { repo.upcomingQueue() }
                    .getOrNull()
                    ?.let { repo.realUpcomingCount(it, ctx.silenceUri) }
                    ?: 0
                _status.value = when {
                    skips == 0 && wasNeverEnding ->
                        "Queue is already empty. Never-Ending turned off."
                    skips == 0 ->
                        "Queue is already empty."
                    left > 0 ->
                        "Cleared $skips songs ($left still queued — try Clear again)."
                    wasNeverEnding ->
                        "Cleared $skips songs. Never-Ending turned off."
                    else ->
                        "Cleared $skips songs from the queue"
                }
            } catch (e: NeedsReauthException) {
                _status.value = e.message
            } catch (e: Exception) {
                _status.value = "Clear failed: ${e.message}"
            } finally {
                RefillGate.endClearPause()
                _clearingQueue.value = false
            }
        }
    }

    private fun isOnContextPlaylist(np: com.swinefeld.partyplayer.remote.NowPlaying?): Boolean {
        val anchor = settings.contextPlaylistUri
        if (anchor.isBlank() || np == null) return false
        return np.contextUri == anchor
    }

    private fun isRealTrack(uri: String?, silenceUri: String?): Boolean {
        val id = Sampler.trackId(uri) ?: return false
        val silenceId = Sampler.trackId(silenceUri)
        return id != silenceId
    }

    /** Play the one-song context playlist, queue every track, skip the silence. */
    private suspend fun playFromAnchor(
        uris: List<String>,
        onProgress: (added: Int, total: Int) -> Unit,
    ): Int {
        val ctx: ContextPlaylist = repo.ensureContextPlaylist()
        remote.setShuffle(false)
        remote.setRepeatOff()
        remote.play(ctx.uri)
        delay(ANCHOR_SETTLE_MS)
        remote.pause()
        val added = if (uris.isNotEmpty()) repo.addToQueue(uris, onProgress) else 0
        if (added > 0) {
            remote.next()
            delay(PLAY_SETTLE_MS)
        }
        remote.resume()
        return added
    }

    fun refreshQueue() {
        viewModelScope.launch {
            _queueLoading.value = true
            try {
                _queue.value = repo.upcomingQueue()
            } catch (_: Exception) {
                _queue.value = QueueResponse()
            } finally {
                _queueLoading.value = false
            }
        }
    }

    fun playPause() { remote.playPause() }

    /**
     * Skip to the next track. Spotify won't advance past the last queued song,
     * so when the queue is running low we first pull fresh random songs from the
     * selected playlists - that way "next" always has somewhere to go.
     */
    fun next() {
        val np = nowPlaying.value
        if (np != null && np.hasTrack) {
            repo.recordSkip(uri = np.uri, artist = np.artist, name = np.title)
            refreshMemory()
        }
        dj.cancelForSkip()
        val upcoming = _queue.value?.queue.orEmpty()
        if (upcoming.size > 1) {
            remote.next()
            scheduleQueueRefresh()
            return
        }
        viewModelScope.launch {
            val added = topUpQueue(settings.setSize.coerceAtLeast(1))
            if (added == 0 && upcoming.isEmpty()) {
                _status.value = if (selectedIds.value.isEmpty()) {
                    "Select playlists to keep the music going."
                } else {
                    "No fresh songs available to skip to."
                }
            }
            remote.next()
            delay(700)
            refreshQueue()
        }
    }

    fun previous() { remote.previous(); scheduleQueueRefresh() }
    fun toggleShuffle() { remote.toggleShuffle() }

    /** Quietly append [count] random songs from the selected playlists. Returns how many were added. */
    private suspend fun topUpQueue(count: Int): Int {
        if (!RefillGate.tryBegin()) return 0
        try {
            val batch = runCatching { repo.sampleFresh(selectedIds.value, count) }.getOrNull()
                ?: return 0
            if (batch.uris.isEmpty()) return 0
            val added = runCatching { repo.addToQueue(batch.uris) }.getOrDefault(0)
            if (added > 0) dj.scheduleAfterRefill(batch)
            return added
        } finally {
            RefillGate.end()
        }
    }

    private fun scheduleQueueRefresh() {
        viewModelScope.launch {
            delay(600)
            refreshQueue()
        }
    }

    fun setNeverEnding(enabled: Boolean) {
        settings.setNeverEnding(enabled)
        if (enabled) {
            NeverEndingService.start(getApplication())
        } else {
            NeverEndingService.stop(getApplication())
        }
    }

    fun logout() {
        setNeverEnding(false)
        remote.disconnect()
        ServiceLocator.session.logout()
        _playlists.value = emptyList()
        _queue.value = null
    }

    private fun PlaylistDto.toUi() = PlaylistUi(
        id = id,
        name = name,
        imageUrl = images.firstOrNull()?.url,
        trackCount = tracks?.total ?: 0,
        owner = owner?.displayName ?: "",
    )

    private companion object {
        const val MAX_CLEAR_SKIPS = 100
        const val CLEAR_SKIP_DELAY_MS = 350L
        /** Max wait for an in-flight Never-Ending / Random add before draining. */
        const val CLEAR_WAIT_REFILL_MS = 60_000
        /** Short settle after App Remote play before queueing the rest (was 1200ms). */
        const val PLAY_SETTLE_MS = 400L
        /** Wait for play(playlist) to attach the one-song context. */
        const val ANCHOR_SETTLE_MS = 800L
    }
}
