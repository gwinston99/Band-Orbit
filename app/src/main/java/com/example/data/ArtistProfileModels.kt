package com.example.data

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

// --- TheAudioDB DTOs ---
@JsonClass(generateAdapter = true)
data class AudioDbSearchResponse(
  val artists: List<AudioDbArtistDto>? = null,
)

@JsonClass(generateAdapter = true)
data class AudioDbArtistDto(
  val idArtist: String? = null,
  val strArtist: String? = null,
  val intFormedYear: String? = null,
  val strStyle: String? = null,
  val strGenre: String? = null,
  val strMood: String? = null,
  val strBiographyEN: String? = null,
  val strCountry: String? = null,
  val strArtistThumb: String? = null,
  val strArtistBanner: String? = null,
  val strArtistFanart: String? = null,
  val strWebsite: String? = null,
)

// --- MusicBrainz DTOs ---
@JsonClass(generateAdapter = true)
data class MusicBrainzSearchResponse(
  val artists: List<MusicBrainzArtistStubDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class MusicBrainzArtistStubDto(
  val id: String,
  val name: String,
  val score: Int? = null,
  val country: String? = null,
  val disambiguation: String? = null,
  val area: MusicBrainzAreaDto? = null,
  @Json(name = "life-span") val lifeSpan: MusicBrainzLifeSpanDto? = null,
  val tags: List<MusicBrainzTagDto>? = null,
)

@JsonClass(generateAdapter = true)
data class MusicBrainzArtistDetailDto(
  val id: String,
  val name: String,
  val country: String? = null,
  val disambiguation: String? = null,
  val area: MusicBrainzAreaDto? = null,
  @Json(name = "begin-area") val beginArea: MusicBrainzAreaDto? = null,
  @Json(name = "life-span") val lifeSpan: MusicBrainzLifeSpanDto? = null,
  val genres: List<MusicBrainzTagDto>? = null,
  val tags: List<MusicBrainzTagDto>? = null,
  val relations: List<MusicBrainzRelationDto>? = null,
)

@JsonClass(generateAdapter = true)
data class MusicBrainzRelationDto(
  val type: String? = null,
  val direction: String? = null,
  val artist: MusicBrainzRelationArtistDto? = null,
)

@JsonClass(generateAdapter = true)
data class MusicBrainzRelationArtistDto(
  val id: String? = null,
  val name: String? = null,
)

@JsonClass(generateAdapter = true)
data class MusicBrainzAreaDto(
  val name: String? = null,
)

@JsonClass(generateAdapter = true)
data class MusicBrainzLifeSpanDto(
  val begin: String? = null,
  val ended: Boolean? = null,
)

@JsonClass(generateAdapter = true)
data class MusicBrainzTagDto(
  val name: String,
  val count: Int = 0,
)

// --- Wikipedia REST Summary DTO ---
@JsonClass(generateAdapter = true)
data class WikipediaSummaryDto(
  val title: String? = null,
  val description: String? = null,
  val extract: String? = null,
  val type: String? = null,
)

// --- Domain Model ---
data class ArtistProfile(
  val artist: Artist,
  val origin: String?,
  val formedYear: String?,
  val briefBio: String?,
  val fullBio: String?,
  val genres: List<String>,
  val moods: List<String>,
  val styles: List<String>,
  val bannerImageUrl: String?,
  val topTracks: List<Track>,
  val sources: List<String>,
)
