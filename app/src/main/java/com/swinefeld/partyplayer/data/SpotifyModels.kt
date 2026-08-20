package com.swinefeld.partyplayer.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PagedPlaylists(
    val items: List<PlaylistDto> = emptyList(),
    val next: String? = null,
    val total: Int = 0,
)

@Serializable
data class PlaylistDto(
    val id: String,
    val name: String = "",
    val uri: String = "",
    val images: List<ImageDto> = emptyList(),
    val tracks: TracksRef? = null,
    val owner: OwnerDto? = null,
)

@Serializable
data class TracksRef(val total: Int = 0)

@Serializable
data class OwnerDto(
    val id: String? = null,
    @SerialName("display_name") val displayName: String? = null,
)

@Serializable
data class CreatePlaylistBody(
    val name: String,
    val description: String = "",
    val public: Boolean = false,
)

@Serializable
data class ReplaceTracksBody(
    val uris: List<String>,
)

@Serializable
data class ImageDto(val url: String = "", val width: Int? = null, val height: Int? = null)

@Serializable
data class PagedPlaylistTracks(
    val items: List<PlaylistItemDto> = emptyList(),
    val next: String? = null,
    val total: Int = 0,
)

@Serializable
data class PlaylistItemDto(val track: TrackDto? = null)

@Serializable
data class TrackDto(
    val id: String? = null,
    val uri: String? = null,
    val name: String = "",
    @SerialName("is_local") val isLocal: Boolean = false,
    val type: String = "track",
    val explicit: Boolean = false,
    val artists: List<ArtistDto> = emptyList(),
    val album: AlbumDto? = null,
    @SerialName("duration_ms") val durationMs: Long = 0,
) {
    val artistName: String get() = artists.firstOrNull()?.name ?: ""
    val albumArtUrl: String? get() = album?.images?.lastOrNull()?.url ?: album?.images?.firstOrNull()?.url
}

@Serializable
data class SearchResponse(
    val tracks: SearchTracksPage? = null,
)

@Serializable
data class SearchTracksPage(
    val items: List<TrackDto> = emptyList(),
)

@Serializable
data class ArtistDto(val name: String = "")

@Serializable
data class AlbumDto(
    val name: String = "",
    val images: List<ImageDto> = emptyList(),
    @SerialName("release_date") val releaseDate: String? = null,
)

@Serializable
data class QueueResponse(
    @SerialName("currently_playing") val currentlyPlaying: TrackDto? = null,
    val queue: List<TrackDto> = emptyList(),
)

@Serializable
data class UserDto(
    val id: String = "",
    @SerialName("display_name") val displayName: String? = null,
    val product: String? = null,
)
