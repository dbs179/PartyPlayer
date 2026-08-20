package com.swinefeld.partyplayer.remote

import android.content.Context
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.spotify.android.appremote.api.ConnectionParams
import com.spotify.android.appremote.api.Connector
import com.spotify.android.appremote.api.SpotifyAppRemote
import com.spotify.protocol.client.Subscription
import com.spotify.protocol.types.Image
import com.spotify.protocol.types.PlayerContext
import com.spotify.protocol.types.PlayerState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NowPlaying(
    val uri: String = "",
    val title: String,
    val artist: String,
    val album: String,
    val isPaused: Boolean,
    val durationMs: Long,
    val positionMs: Long,
    val isShuffling: Boolean,
    val contextUri: String = "",
) {
    val hasTrack: Boolean get() = title.isNotBlank() || artist.isNotBlank()
}

/**
 * Wraps the Spotify App Remote connection for playback control + a live
 * now-playing stream. Audio plays through the installed Spotify app; this only
 * controls and observes it. Requires Spotify Premium.
 */
class SpotifyRemote(
    private val appContext: Context,
    private val clientId: String,
    private val redirectUri: String,
) {
    private var appRemote: SpotifyAppRemote? = null
    private var subscription: Subscription<PlayerState>? = null
    private var contextSubscription: Subscription<PlayerContext>? = null
    private var lastImageId: String? = null
    private var lastContextUri: String = ""

    private companion object {
        const val TAG = "PartyPlayerRemote"
        /** [com.spotify.android.appremote.api.PlayerApi] Repeat.OFF */
        const val REPEAT_OFF = 0
    }

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _nowPlaying = MutableStateFlow<NowPlaying?>(null)
    val nowPlaying: StateFlow<NowPlaying?> = _nowPlaying.asStateFlow()

    private val _albumArt = MutableStateFlow<ImageBitmap?>(null)
    val albumArt: StateFlow<ImageBitmap?> = _albumArt.asStateFlow()

    fun isSpotifyInstalled(): Boolean = SpotifyAppRemote.isSpotifyInstalled(appContext)

    /**
     * Connect to the Spotify app. [context] should be an **Activity** context:
     * the App Remote SDK can only display its authorization ("Allow") screen
     * from an Activity. Connecting with the application context makes the first
     * authorization fail with UserNotAuthorizedException.
     */
    fun connect(
        context: Context,
        showAuthView: Boolean = true,
        onResult: (Boolean, String?) -> Unit = { _, _ -> },
    ) {
        if (appRemote?.isConnected == true) {
            _connected.value = true
            onResult(true, null)
            return
        }
        val params = ConnectionParams.Builder(clientId)
            .setRedirectUri(redirectUri)
            .showAuthView(showAuthView)
            .build()

        SpotifyAppRemote.connect(context, params, object : Connector.ConnectionListener {
            override fun onConnected(remote: SpotifyAppRemote) {
                Log.i(TAG, "App Remote connected")
                appRemote = remote
                _connected.value = true
                subscribeToState(remote)
                onResult(true, null)
            }

            override fun onFailure(error: Throwable) {
                Log.e(TAG, "App Remote connect failed: ${error.javaClass.simpleName}: ${error.message}", error)
                _connected.value = false
                onResult(false, "${error.javaClass.simpleName}: ${error.message}")
            }
        })
    }

    private fun subscribeToState(remote: SpotifyAppRemote) {
        subscription?.cancel()
        contextSubscription?.cancel()
        contextSubscription = remote.playerApi.subscribeToPlayerContext()
            .setEventCallback { ctx ->
                lastContextUri = ctx?.uri.orEmpty()
                _nowPlaying.value = _nowPlaying.value?.copy(contextUri = lastContextUri)
            }
        subscription = remote.playerApi.subscribeToPlayerState()
            .setEventCallback { state ->
                val track = state.track
                _nowPlaying.value = NowPlaying(
                    uri = track?.uri ?: "",
                    title = track?.name ?: "",
                    artist = track?.artist?.name ?: "",
                    album = track?.album?.name ?: "",
                    isPaused = state.isPaused,
                    durationMs = track?.duration ?: 0L,
                    positionMs = state.playbackPosition,
                    isShuffling = state.playbackOptions?.isShuffling ?: false,
                    contextUri = lastContextUri,
                )
                val imageId = track?.imageUri?.raw
                if (track == null) {
                    _albumArt.value = null
                    lastImageId = null
                } else if (imageId != null && imageId != lastImageId) {
                    lastImageId = imageId
                    remote.imagesApi.getImage(track.imageUri, Image.Dimension.LARGE)
                        .setResultCallback { bitmap -> _albumArt.value = bitmap.asImageBitmap() }
                }
            }
    }

    fun playPause() {
        val paused = _nowPlaying.value?.isPaused ?: true
        if (paused) appRemote?.playerApi?.resume() else appRemote?.playerApi?.pause()
    }

    fun play(uri: String) { appRemote?.playerApi?.play(uri) }
    fun resume() { appRemote?.playerApi?.resume() }
    fun pause() { appRemote?.playerApi?.pause() }
    fun next() { appRemote?.playerApi?.skipNext() }
    fun setShuffle(enabled: Boolean) { appRemote?.playerApi?.setShuffle(enabled) }
    fun setRepeatOff() { appRemote?.playerApi?.setRepeat(REPEAT_OFF) }
    fun previous() { appRemote?.playerApi?.skipPrevious() }
    fun toggleShuffle() { appRemote?.playerApi?.toggleShuffle() }

    fun disconnect() {
        subscription?.cancel()
        subscription = null
        contextSubscription?.cancel()
        contextSubscription = null
        lastContextUri = ""
        appRemote?.let { SpotifyAppRemote.disconnect(it) }
        appRemote = null
        _connected.value = false
    }
}
