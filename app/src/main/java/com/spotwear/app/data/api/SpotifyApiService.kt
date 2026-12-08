package com.spotwear.app.data.api

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface SpotifyApiService {

    @GET("v1/me")
    suspend fun getCurrentUser(
        @Header("Authorization") auth: String
    ): UserProfileDto

    @GET("v1/me/player")
    suspend fun getPlaybackState(
        @Header("Authorization") auth: String
    ): Response<PlaybackStateDto>

    @PUT("v1/me/player/play")
    suspend fun startResumePlayback(
        @Header("Authorization") auth: String,
        @Query("device_id") deviceId: String? = null,
        @Body body: StartPlaybackBody? = null
    ): Response<Unit>

    @PUT("v1/me/player/pause")
    suspend fun pausePlayback(
        @Header("Authorization") auth: String,
        @Query("device_id") deviceId: String? = null
    ): Response<Unit>

    @POST("v1/me/player/next")
    suspend fun skipToNext(
        @Header("Authorization") auth: String,
        @Query("device_id") deviceId: String? = null
    ): Response<Unit>

    @POST("v1/me/player/previous")
    suspend fun skipToPrevious(
        @Header("Authorization") auth: String,
        @Query("device_id") deviceId: String? = null
    ): Response<Unit>

    @PUT("v1/me/player/seek")
    suspend fun seekToPosition(
        @Header("Authorization") auth: String,
        @Query("position_ms") positionMs: Long
    ): Response<Unit>

    @PUT("v1/me/player/volume")
    suspend fun setVolume(
        @Header("Authorization") auth: String,
        @Query("volume_percent") volumePercent: Int
    ): Response<Unit>

    @PUT("v1/me/player/shuffle")
    suspend fun setShuffle(
        @Header("Authorization") auth: String,
        @Query("state") state: Boolean
    ): Response<Unit>

    @PUT("v1/me/player/repeat")
    suspend fun setRepeat(
        @Header("Authorization") auth: String,
        @Query("state") state: String
    ): Response<Unit>

    @GET("v1/me/player/devices")
    suspend fun getAvailableDevices(
        @Header("Authorization") auth: String
    ): DevicesResponseDto

    @PUT("v1/me/player")
    suspend fun transferPlayback(
        @Header("Authorization") auth: String,
        @Body body: TransferPlaybackBody
    ): Response<Unit>

    @GET("v1/me/player/queue")
    suspend fun getQueue(
        @Header("Authorization") auth: String
    ): QueueResponseDto

    @POST("v1/me/player/queue")
    suspend fun addToQueue(
        @Header("Authorization") auth: String,
        @Query("uri") uri: String
    ): Response<Unit>

    @GET("v1/me/playlists")
    suspend fun getUserPlaylists(
        @Header("Authorization") auth: String,
        @Query("limit") limit: Int = 20
    ): PagingDto<PlaylistDto>

    @GET("v1/playlists/{playlist_id}/tracks")
    suspend fun getPlaylistTracks(
        @Header("Authorization") auth: String,
        @Path("playlist_id") playlistId: String,
        @Query("limit") limit: Int = 30
    ): PagingDto<PlaylistTrackItemDto>

    @GET("v1/me/tracks")
    suspend fun getLikedSongs(
        @Header("Authorization") auth: String,
        @Query("limit") limit: Int = 30
    ): PagingDto<SavedTrackItemDto>

    @PUT("v1/me/tracks")
    suspend fun saveTracks(
        @Header("Authorization") auth: String,
        @Query("ids") ids: String
    ): Response<Unit>

    @DELETE("v1/me/tracks")
    suspend fun removeTracks(
        @Header("Authorization") auth: String,
        @Query("ids") ids: String
    ): Response<Unit>

    @GET("v1/me/tracks/contains")
    suspend fun checkSavedTracks(
        @Header("Authorization") auth: String,
        @Query("ids") ids: String
    ): List<Boolean>

    @GET("v1/me/player/recently-played")
    suspend fun getRecentlyPlayed(
        @Header("Authorization") auth: String,
        @Query("limit") limit: Int = 15
    ): PagingDto<PlayHistoryItemDto>

    @GET("v1/me/albums")
    suspend fun getSavedAlbums(
        @Header("Authorization") auth: String,
        @Query("limit") limit: Int = 20
    ): PagingDto<SavedAlbumItemDto>

    @GET("v1/search")
    suspend fun search(
        @Header("Authorization") auth: String,
        @Query("q") query: String,
        @Query("type") types: String = "track,playlist",
        @Query("limit") limit: Int = 15
    ): SearchResponseDto
}
