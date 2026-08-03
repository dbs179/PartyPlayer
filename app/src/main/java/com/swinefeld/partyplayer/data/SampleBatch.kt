package com.swinefeld.partyplayer.data

/** One Random / Never-Ending set produced by [SpotifyRepository.sampleFresh]. */
data class SampleBatch(
    val uris: List<String>,
    val lane: String?,
    val mood: String,
    val tracks: List<SampleTrack>,
    val discoveryCount: Int,
)

data class SampleTrack(
    val uri: String,
    val id: String,
    val name: String,
    val artist: String,
    val discovered: Boolean = false,
    /** True when the track came from Discover / lane hits (not the playlist pool). */
    val fromOutsidePool: Boolean = false,
)
