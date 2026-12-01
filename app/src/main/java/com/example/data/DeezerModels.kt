package com.example.data

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class DeezerArtistListResponse(
  val data: List<DeezerArtistDto> = emptyList(),
  val total: Int? = null,
)

@JsonClass(generateAdapter = true)
data class DeezerArtistDto(
  val id: Long,
  val name: String,
  val link: String? = null,
  val picture: String? = null,
  @Json(name = "picture_small") val pictureSmall: String? = null,
  @Json(name = "picture_medium") val pictureMedium: String? = null,
  @Json(name = "picture_big") val pictureBig: String? = null,
  @Json(name = "picture_xl") val pictureXl: String? = null,
  @Json(name = "nb_album") val nbAlbum: Int = 0,
  @Json(name = "nb_fan") val nbFan: Int = 0,
)

@JsonClass(generateAdapter = true)
data class DeezerTrackListResponse(
  val data: List<DeezerTrackDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class DeezerTrackDto(
  val id: Long,
  val title: String,
  @Json(name = "title_short") val titleShort: String? = null,
  val duration: Int = 0,
  val preview: String? = null,
  val album: DeezerAlbumDto? = null,
  val artist: DeezerTrackArtistDto? = null,
)

@JsonClass(generateAdapter = true)
data class DeezerAlbumDto(
  val id: Long,
  val title: String,
  @Json(name = "cover_medium") val coverMedium: String? = null,
  @Json(name = "cover_big") val coverBig: String? = null,
)

@JsonClass(generateAdapter = true)
data class DeezerTrackArtistDto(
  val id: Long,
  val name: String,
)

data class Artist(
  val id: Long,
  val name: String,
  val imageUrl: String?,
  val heroImageUrl: String?,
  val fanCount: Int,
  val albumCount: Int,
  val link: String?,
)

data class Track(
  val id: Long,
  val title: String,
  val artistName: String,
  val albumTitle: String,
  val coverUrl: String?,
  val durationSeconds: Int,
  val previewUrl: String?,
)

data class ArtistOrbitData(
  val artist: Artist,
  val relatedArtists: List<Artist>,
  val topTracks: List<Track>,
)

data class SecondOrderArtist(
  val artist: Artist,
  val connectedVia: List<Artist>,
)

data class SecondOrderOrbitData(
  val centerArtistId: Long,
  val innerParents: List<Artist>,
  val secondOrderArtists: List<SecondOrderArtist>,
)

fun DeezerArtistDto.toDomain(): Artist {
  val bestThumb = pictureBig ?: pictureMedium ?: pictureSmall ?: picture
  val bestHero = pictureXl ?: pictureBig ?: pictureMedium ?: picture
  return Artist(
    id = id,
    name = name,
    imageUrl = bestThumb?.takeIf { it.isNotBlank() },
    heroImageUrl = bestHero?.takeIf { it.isNotBlank() },
    fanCount = nbFan,
    albumCount = nbAlbum,
    link = link,
  )
}

fun DeezerTrackDto.toDomain(fallbackArtistName: String): Track {
  return Track(
    id = id,
    title = titleShort?.takeIf { it.isNotBlank() } ?: title,
    artistName = artist?.name?.takeIf { it.isNotBlank() } ?: fallbackArtistName,
    albumTitle = album?.title.orEmpty(),
    coverUrl = (album?.coverMedium ?: album?.coverBig)?.takeIf { it.isNotBlank() },
    durationSeconds = duration,
    previewUrl = preview?.takeIf { it.isNotBlank() },
  )
}

fun formatFanCount(fans: Int): String {
  return when {
    fans >= 1_000_000 -> String.format("%.1fM", fans / 1_000_000f)
    fans >= 10_000 -> String.format("%.0fK", fans / 1_000f)
    fans >= 1_000 -> String.format("%.1fK", fans / 1_000f)
    else -> fans.toString()
  }
}

fun formatDuration(seconds: Int): String {
  val mins = seconds / 60
  val secs = seconds % 60
  return "%d:%02d".format(mins, secs)
}
