package com.swinefeld.partyplayer

import android.content.Context
import com.swinefeld.partyplayer.auth.AuthManager
import com.swinefeld.partyplayer.auth.SpotifySession
import com.swinefeld.partyplayer.auth.TokenStore
import com.swinefeld.partyplayer.data.LyricsClient
import com.swinefeld.partyplayer.data.Network
import com.swinefeld.partyplayer.data.NetworkGate
import com.swinefeld.partyplayer.data.SpotifyApi
import com.swinefeld.partyplayer.data.SpotifyRepository
import com.swinefeld.partyplayer.dj.DjAnnounceController
import com.swinefeld.partyplayer.dj.HomeAssistantClient
import com.swinefeld.partyplayer.queue.ContextAnchor
import com.swinefeld.partyplayer.queue.PlayHistory
import com.swinefeld.partyplayer.queue.QueueOrigin
import com.swinefeld.partyplayer.queue.QueueSettings
import com.swinefeld.partyplayer.dj.DjPhraseMemory
import com.swinefeld.partyplayer.queue.genres.DiscoverService
import com.swinefeld.partyplayer.queue.genres.EraHitsService
import com.swinefeld.partyplayer.queue.genres.GenreCache
import com.swinefeld.partyplayer.queue.genres.LaneHitsService
import com.swinefeld.partyplayer.queue.genres.LastFmClient
import com.swinefeld.partyplayer.remote.SpotifyRemote

/** Minimal manual dependency container, initialized from [PartyPlayerApp]. */
object ServiceLocator {

    private lateinit var appContext: Context

    val clientId: String get() = BuildConfig.SPOTIFY_CLIENT_ID
    val redirectUri: String get() = BuildConfig.SPOTIFY_REDIRECT_URI

    val tokenStore: TokenStore by lazy { TokenStore(appContext) }
    val session: SpotifySession by lazy { SpotifySession(tokenStore, clientId) }
    val api: SpotifyApi by lazy { Network.createApi(session) }
    val playHistory: PlayHistory by lazy { PlayHistory(appContext) }
    val queueOrigin: QueueOrigin by lazy { QueueOrigin(appContext) }
    val lyricsClient: LyricsClient by lazy { LyricsClient() }
    val settings: QueueSettings by lazy { QueueSettings(appContext) }
    val contextAnchor: ContextAnchor by lazy { ContextAnchor(api, settings) }
    val networkGate: NetworkGate by lazy { NetworkGate(appContext) }

    val lastFmClient: LastFmClient by lazy {
        LastFmClient(apiKeyProvider = { settings.lastFmKey() })
    }
    val genreCache: GenreCache by lazy { GenreCache(appContext, lastFmClient) }
    val djPhraseMemory: DjPhraseMemory by lazy { DjPhraseMemory(appContext) }

    val repository: SpotifyRepository by lazy {
        lateinit var repo: SpotifyRepository
        val discover = DiscoverService(
            lastFm = lastFmClient,
            genreCache = genreCache,
            findTrack = { artist, title -> repo.findTrackUri(artist, title) },
        )
        val laneHits = LaneHitsService(
            context = appContext,
            lastFm = lastFmClient,
            genreCache = genreCache,
            findTrack = { artist, title -> repo.findTrackUri(artist, title) },
            searchGenre = { q, limit, offset -> repo.searchTracks(q, limit, offset) },
        )
        val eraHits = EraHitsService(
            context = appContext,
            lastFm = lastFmClient,
            genreCache = genreCache,
            findTrack = { artist, title -> repo.findTrackUri(artist, title) },
            searchTracks = { q, limit, offset -> repo.searchTracks(q, limit, offset) },
        )
        repo = SpotifyRepository(
            context = appContext,
            api = api,
            history = playHistory,
            settings = settings,
            genreCache = genreCache,
            discoverService = discover,
            laneHitsService = laneHits,
            eraHitsService = eraHits,
            network = networkGate,
            origin = queueOrigin,
            contextAnchor = contextAnchor,
        )
        repo
    }
    val remote: SpotifyRemote by lazy { SpotifyRemote(appContext, clientId, redirectUri) }

    val homeAssistant: HomeAssistantClient by lazy {
        HomeAssistantClient(
            context = appContext,
            urlProvider = { settings.haUrlValue() },
            tokenProvider = { settings.haTokenValue() },
        )
    }

    private val announceHomeAssistant: HomeAssistantClient by lazy {
        HomeAssistantClient(
            context = appContext,
            urlProvider = { settings.haUrlValue() },
            tokenProvider = { settings.haTokenValue() },
            client = HomeAssistantClient.announceClient(),
        )
    }

    val djAnnounce: DjAnnounceController by lazy {
        DjAnnounceController(
            context = appContext,
            settings = settings,
            remote = remote,
            ha = homeAssistant,
            network = networkGate,
            announceHa = announceHomeAssistant,
        )
    }

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /** AuthManager owns an AuthorizationService tied to an Activity-capable context. */
    fun createAuthManager(context: Context): AuthManager =
        AuthManager(context, clientId, redirectUri, tokenStore, session)
}
