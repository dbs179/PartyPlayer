package com.swinefeld.partyplayer.queue

import android.util.Log
import com.swinefeld.partyplayer.data.NeedsReauthException
import com.swinefeld.partyplayer.data.PlaylistDto
import com.swinefeld.partyplayer.data.ReplaceTracksBody
import com.swinefeld.partyplayer.data.SpotifyApi
import com.swinefeld.partyplayer.data.TrackDto

/**
 * Spotify has no empty context. Playing a track URI attaches that song's album,
 * so GET /me/player/queue stays filled with ~20 album/playlist tracks forever.
 *
 * We keep a private one-track playlist (short silence) and play *that* as the
 * context, then add Party Player songs to the user queue. After those songs
 * the context has nothing left, so the queue can actually empty.
 */
class ContextAnchor(
    private val api: SpotifyApi,
    private val settings: QueueSettings,
) {
    suspend fun ensure(): ContextPlaylist {
        val silenceUri = settings.contextSilenceUri.ifBlank { findSilenceUri() }
            .also { settings.contextSilenceUri = it }

        val playlist = resolveExisting()
            ?: throw IllegalStateException(
                "Couldn't find your “$PLAYLIST_NAME” playlist. " +
                    "Check the name in Spotify, then try again.",
            )
        ensureSingleTrack(playlist.id, silenceUri)

        val uri = playlist.uri.ifBlank { "spotify:playlist:${playlist.id}" }
        settings.contextPlaylistId = playlist.id
        settings.contextPlaylistUri = uri
        settings.removeFromSelected(playlist.id)
        return ContextPlaylist(id = playlist.id, uri = uri, silenceUri = silenceUri)
    }

    fun isHiddenFromMix(playlist: PlaylistDto, userId: String?): Boolean {
        if (playlist.id == settings.contextPlaylistId) return true
        return isAnchorName(playlist.name) &&
            (userId == null || playlist.owner?.id == userId)
    }

    private suspend fun resolveExisting(): PlaylistDto? {
        val cachedId = settings.contextPlaylistId
        if (cachedId.isNotBlank()) {
            val cached = runCatching { api.getPlaylist(cachedId) }.getOrNull()
            if (cached != null && isPreferredAnchorName(cached.name)) return cached
            settings.contextPlaylistId = ""
            settings.contextPlaylistUri = ""
        }
        val me = runCatching { api.getMe().id }.getOrNull()
        var offset = 0
        var fallback: PlaylistDto? = null
        while (offset < 400) {
            val page = api.getPlaylists(limit = 50, offset = offset)
            if (page.items.isEmpty()) break
            val matches = page.items.filter { isPreferredAnchorName(it.name) }
            val owned = matches.firstOrNull { me != null && it.owner?.id == me }
            if (owned != null) return owned
            if (fallback == null) fallback = matches.firstOrNull()
            offset += page.items.size
            if (page.next.isNullOrBlank()) break
        }
        return fallback
    }

    private suspend fun ensureSingleTrack(playlistId: String, silenceUri: String) {
        val current = runCatching {
            api.getPlaylistTracks(playlistId, limit = 5, offset = 0)
        }.getOrNull()
        val only = current?.items?.mapNotNull { it.track?.uri }?.filter { it.isNotBlank() }.orEmpty()
        if (only.size == 1 && only.first() == silenceUri) return
        val response = api.replacePlaylistTracks(playlistId, ReplaceTracksBody(listOf(silenceUri)))
        if (!response.isSuccessful) {
            if (response.code() == 403 || response.code() == 401) throw NeedsReauthException()
            throw IllegalStateException("Couldn't update “$PLAYLIST_NAME” (${response.code()})")
        }
    }

    private suspend fun findSilenceUri(): String {
        var best: TrackDto? = null
        for (query in SILENCE_QUERIES) {
            val items = runCatching {
                api.search(q = query, type = "track", limit = 15).tracks?.items.orEmpty()
            }.getOrDefault(emptyList())
            for (track in items) {
                val uri = track.uri ?: continue
                if (track.durationMs !in 1..MAX_SILENCE_MS) continue
                if (best == null || silenceScore(track) < silenceScore(best)) best = track
            }
            if (best != null && best.durationMs in TARGET_SILENCE_MS) break
        }
        val uri = best?.uri
        if (uri.isNullOrBlank()) {
            throw IllegalStateException(
                "Couldn't find a short silence track on Spotify to put in “$PLAYLIST_NAME”.",
            )
        }
        Log.i(TAG, "Silence context track ${best?.durationMs}ms $uri")
        return uri
    }

    /** Prefer ~3s silence; shorter/longer tracks score worse. */
    private fun silenceScore(track: TrackDto): Long =
        kotlin.math.abs(track.durationMs - 3_000L)

    companion object {
        const val PLAYLIST_NAME = "X - Party Player"
        val ANCHOR_NAMES = setOf("X - Party Player", "Party Player")

        private const val TAG = "ContextAnchor"
        private const val MAX_SILENCE_MS = 15_000L
        private val TARGET_SILENCE_MS = 2_500L..4_000L
        private val SILENCE_QUERIES = listOf(
            "3 seconds of silence",
            "1 second silence",
            "silence",
        )

        fun isPreferredAnchorName(name: String?): Boolean =
            PLAYLIST_NAME.equals(name?.trim().orEmpty(), ignoreCase = true)

        fun isAnchorName(name: String?): Boolean {
            val trimmed = name?.trim().orEmpty()
            return ANCHOR_NAMES.any { it.equals(trimmed, ignoreCase = true) }
        }
    }
}

data class ContextPlaylist(
    val id: String,
    val uri: String,
    val silenceUri: String,
)
