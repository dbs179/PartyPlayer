package com.swinefeld.partyplayer.data

import com.swinefeld.partyplayer.queue.TrackOrigin

/** One Random / Never-Ending set produced by [SpotifyRepository.sampleFresh]. */
data class SampleBatch(
    val uris: List<String>,
    val lane: String?,
    val mood: String,
    val tracks: List<SampleTrack>,
    val discoveryCount: Int,
    val decade: String? = null,
    val rotated: Boolean = false,
    /** Display name when this set is a same-artist showcase. */
    val showcaseArtist: String? = null,
)

data class SampleTrack(
    val uri: String,
    val id: String,
    val name: String,
    val artist: String,
    val discovered: Boolean = false,
    /** True when the track came from Discover / lane / era hits (not the playlist pool). */
    val fromOutsidePool: Boolean = false,
    val origin: TrackOrigin = TrackOrigin.Playlist,
    val year: Int? = null,
)
