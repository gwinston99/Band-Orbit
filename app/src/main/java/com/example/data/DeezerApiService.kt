package com.example.data

import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface DeezerApiService {

  @GET("search/artist")
  suspend fun searchArtists(
    @Query("q") query: String,
    @Query("limit") limit: Int = 10,
  ): DeezerArtistListResponse

  @GET("search/track")
  suspend fun searchTracks(
    @Query("q") query: String,
    @Query("limit") limit: Int = 6,
  ): DeezerTrackListResponse

  @GET("artist/{id}")
  suspend fun getArtist(
    @Path("id") artistId: Long,
  ): DeezerArtistDto

  @GET("artist/{id}/related")
  suspend fun getRelatedArtists(
    @Path("id") artistId: Long,
    @Query("limit") limit: Int = 24,
  ): DeezerArtistListResponse

  @GET("artist/{id}/top")
  suspend fun getTopTracks(
    @Path("id") artistId: Long,
    @Query("limit") limit: Int = 6,
  ): DeezerTrackListResponse

  @GET("artist/{id}/albums")
  suspend fun getArtistAlbums(
    @Path("id") artistId: Long,
    @Query("limit") limit: Int = 12,
  ): DeezerArtistAlbumListResponse

  @GET("album/{id}/tracks")
  suspend fun getAlbumTracks(
    @Path("id") albumId: Long,
    @Query("limit") limit: Int = 20,
  ): DeezerTrackListResponse
}
