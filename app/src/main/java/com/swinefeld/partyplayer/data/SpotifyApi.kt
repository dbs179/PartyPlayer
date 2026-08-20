package com.swinefeld.partyplayer.data

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.POST
import retrofit2.http.Query

interface SpotifyApi {

    @GET("v1/me")
    suspend fun getMe(): UserDto

    @GET("v1/me/playlists")
    suspend fun getPlaylists(
        @Query("limit") limit: Int = 50,
        @Query("offset") offset: Int = 0,
    ): PagedPlaylists

    @GET("v1/playlists/{id}")
    suspend fun getPlaylist(@Path("id") playlistId: String): PlaylistDto

    @POST("v1/me/playlists")
    suspend fun createPlaylist(@Body body: CreatePlaylistBody): PlaylistDto

    @PUT("v1/playlists/{id}/tracks")
    suspend fun replacePlaylistTracks(
        @Path("id") playlistId: String,
        @Body body: ReplaceTracksBody,
    ): Response<Unit>

    @GET("v1/playlists/{id}/tracks")
    suspend fun getPlaylistTracks(
        @Path("id") playlistId: String,
        @Query("limit") limit: Int = 100,
        @Query("offset") offset: Int = 0,
        @Query("fields") fields: String =
            "items(track(uri,name,is_local,type,explicit,artists(name),album(release_date))),total,next",
    ): PagedPlaylistTracks

    @GET("v1/me/player/queue")
    suspend fun getQueue(): QueueResponse

    @POST("v1/me/player/queue")
    suspend fun addToQueue(@Query("uri") uri: String): Response<Unit>

    @GET("v1/search")
    suspend fun search(
        @Query("q") q: String,
        @Query("type") type: String = "track",
        @Query("limit") limit: Int = 5,
        @Query("offset") offset: Int = 0,
    ): SearchResponse

    @PUT("v1/me/tracks")
    suspend fun saveTracks(@Query("ids") ids: String): Response<Unit>
}
