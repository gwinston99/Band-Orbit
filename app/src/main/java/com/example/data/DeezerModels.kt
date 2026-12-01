package com.example.data

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import java.util.Locale
import kotlin.math.abs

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
data class DeezerArtistAlbumListResponse(
  val data: List<DeezerArtistAlbumDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class DeezerArtistAlbumDto(
  val id: Long,
  val title: String,
  @Json(name = "record_type") val recordType: String? = null,
  @Json(name = "cover_medium") val coverMedium: String? = null,
  @Json(name = "cover_big") val coverBig: String? = null,
)

@JsonClass(generateAdapter = true)
data class DeezerTrackArtistDto(
  val id: Long,
  val name: String,
)

// --- Domain Models ---

enum class PlaylistStyle(
  val id: String,
  val label: String,
  val badge: String,
  val description: String,
  val promptVerb: String,
  val itemLabel: String,
  val youtubeHint: String,
) {
  DEEP_CUTS(
    id = "deep-cuts",
    label = "Deep Cuts",
    badge = "DEEP CUT",
    description = "Skip the radio hits for cult album tracks, B-sides & underrated gems",
    promptVerb = "DEEP CUTS",
    itemLabel = "deep cuts",
    youtubeHint = "official audio",
  ),
  HIGH_ENERGY(
    id = "high-energy",
    label = "High Energy",
    badge = "HIGH ENERGY",
    description = "Loud, uptempo & driving standouts built for momentum",
    promptVerb = "HIGH ENERGY",
    itemLabel = "high-energy tracks",
    youtubeHint = "official audio",
  ),
  FOCUS(
    id = "focus",
    label = "Focus",
    badge = "FOCUS",
    description = "Instrumentals, hypnotic grooves & steady textures for deep work",
    promptVerb = "FOCUS",
    itemLabel = "focus tracks",
    youtubeHint = "official audio",
  ),
  LIVE(
    id = "live",
    label = "Live",
    badge = "LIVE",
    description = "Iconic live albums, onstage renditions & studio sessions",
    promptVerb = "LIVE PERFORMANCES",
    itemLabel = "live tracks",
    youtubeHint = "live performance",
  ),
  CHILL(
    id = "chill",
    label = "Chill",
    badge = "CHILL",
    description = "Mellow, atmospheric, downtempo & late-night cuts",
    promptVerb = "CHILL",
    itemLabel = "chill tracks",
    youtubeHint = "official audio",
  ),
}

data class Artist(
  val id: Long,
  val name: String,
  val imageUrl: String?,
  val heroImageUrl: String?,
  val fanCount: Int,
  val albumCount: Int,
  val link: String?,
  val externalOnly: Boolean = false,
  val category: String? = null,
  val source: String? = null,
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

data class ResearchSource(
  val uri: String,
  val title: String,
  val domainLabel: String,
)

data class AllMusicCategoryGroup(
  val key: String,
  val heading: String,
  val artists: List<Artist>,
)

data class OrbitResearchSummary(
  val primarySource: String,
  val allMusicCategories: List<AllMusicCategoryGroup>,
  val lastFmSimilar: List<Artist>,
  val lastFmTags: List<String>,
  val sideProjectNotes: List<String>,
  val transparencyNote: String?,
  val sources: List<ResearchSource>,
)

data class ArtistOrbitData(
  val artist: Artist,
  val relatedArtists: List<Artist>,
  val topTracks: List<Track>,
  val research: OrbitResearchSummary? = null,
)

data class SecondOrderConnection(
  val viaArtist: String,
  val viaArtistId: Long,
  val relationship: String,
  val source: String,
)

data class SecondOrderArtist(
  val artist: Artist,
  val connectedVia: List<Artist>,
  val connections: List<SecondOrderConnection> = emptyList(),
  val isRecurring: Boolean = connections.size >= 2 || connectedVia.size >= 2,
)

data class LineageGroup(
  val parent: Artist,
  val discoveries: List<SecondOrderArtist>,
)

data class SecondOrderOrbitData(
  val centerArtistId: Long,
  val innerParents: List<Artist>,
  val secondOrderArtists: List<SecondOrderArtist>,
  val recurringSecondOrder: List<SecondOrderArtist> = secondOrderArtists.filter { it.isRecurring },
  val lineageGroups: List<LineageGroup> = emptyList(),
  val expandedCount: Int = innerParents.size,
  val totalFirstOrderCount: Int = innerParents.size,
  val transparencyNote: String? = null,
  val sources: List<ResearchSource> = emptyList(),
)

fun DeezerArtistDto.toDomain(
  category: String? = null,
  source: String? = null,
): Artist {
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
    externalOnly = false,
    category = category,
    source = source,
  )
}

fun createExternalArtist(
  name: String,
  category: String? = null,
  source: String? = null,
): Artist {
  val clean = name.trim()
  val normalized = normalizeArtistKey(clean)
  val stableNegativeId = -(abs(normalized.hashCode().toLong()) + 1L)
  return Artist(
    id = stableNegativeId,
    name = clean,
    imageUrl = null,
    heroImageUrl = null,
    fanCount = 0,
    albumCount = 0,
    link = null,
    externalOnly = true,
    category = category,
    source = source,
  )
}

fun normalizeArtistKey(name: String): String {
  return name.trim()
    .lowercase(Locale.US)
    .replace(Regex("[^a-z0-9]+"), " ")
    .trim()
}

fun DeezerTrackDto.toDomain(
  fallbackArtistName: String,
  fallbackAlbumTitle: String = "",
  fallbackCoverUrl: String? = null,
): Track {
  return Track(
    id = id,
    title = titleShort?.takeIf { it.isNotBlank() } ?: title,
    artistName = artist?.name?.takeIf { it.isNotBlank() } ?: fallbackArtistName,
    albumTitle = album?.title?.takeIf { it.isNotBlank() } ?: fallbackAlbumTitle,
    coverUrl = (album?.coverMedium ?: album?.coverBig ?: fallbackCoverUrl)?.takeIf { it.isNotBlank() },
    durationSeconds = duration,
    previewUrl = preview?.takeIf { it.isNotBlank() },
  )
}

fun sanitizeNoEmDash(raw: String): String {
  return raw
    .replace("\u2014", "-")
    .replace("\u2013", "-")
    .replace("  ", " ")
    .trim()
}

fun formatFanCount(fans: Int): String {
  return when {
    fans >= 1_000_000 -> String.format(Locale.US, "%.1fM", fans / 1_000_000f)
    fans >= 10_000 -> String.format(Locale.US, "%.0fK", fans / 1_000f)
    fans >= 1_000 -> String.format(Locale.US, "%.1fK", fans / 1_000f)
    else -> fans.toString()
  }
}

fun formatDuration(seconds: Int): String {
  val mins = seconds / 60
  val secs = seconds % 60
  return "%d:%02d".format(Locale.US, mins, secs)
}
