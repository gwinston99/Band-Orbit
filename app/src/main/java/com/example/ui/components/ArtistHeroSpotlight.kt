package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.audio.AudioPlaybackState
import com.example.data.Artist
import com.example.data.ArtistOrbitData
import com.example.data.Track
import com.example.data.formatDuration
import com.example.data.formatFanCount

@Composable
fun ArtistHeroSpotlight(
  orbit: ArtistOrbitData,
  alternateMatches: List<Artist>,
  audioState: AudioPlaybackState,
  onSelectAlternate: (Artist) -> Unit,
  onOpenArtistProfile: (Artist) -> Unit,
  onOpenYtmPlaylistBuilder: () -> Unit,
  onToggleTrack: (Track) -> Unit,
  modifier: Modifier = Modifier,
) {
  val artist = orbit.artist

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Alternate search match switcher when multiple bands matched the query
    if (alternateMatches.isNotEmpty()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "OTHER MATCHES",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        alternateMatches.forEach { alt ->
          Surface(
            onClick = { onSelectAlternate(alt) },
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
              .heightIn(min = 38.dp)
              .testTag("alternate_artist_${alt.id}"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              AsyncImage(
                model = alt.imageUrl,
                contentDescription = stringResource(R.string.artist_photo_cd, alt.name),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                  .size(20.dp)
                  .clip(CircleShape)
                  .background(MaterialTheme.colorScheme.surfaceContainerHighest),
              )
              Text(
                text = alt.name,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }

    // Main Artist Vinyl Spotlight Card
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.surfaceContainer,
      modifier = Modifier
        .fillMaxWidth()
        .border(
          width = 1.dp,
          color = MaterialTheme.colorScheme.outlineVariant,
          shape = RoundedCornerShape(24.dp),
        )
        .testTag("focused_artist_card"),
    ) {
      Box(modifier = Modifier.fillMaxWidth()) {
        // Soft hero artist image backdrop with moody vinyl gradient scrim
        if (artist.heroImageUrl != null) {
          AsyncImage(
            model = artist.heroImageUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = 0.24f,
            modifier = Modifier
              .matchParentSize(),
          )
        }
        Box(
          modifier = Modifier
            .matchParentSize()
            .background(
              Brush.horizontalGradient(
                listOf(
                  MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f),
                  MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f),
                  MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                )
              )
            )
        )

        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          // Tappable Artist Header -> Brief Profile (Genres, Moods, Styles)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(16.dp))
              .clickable { onOpenArtistProfile(artist) }
              .padding(4.dp)
              .testTag("focused_artist_profile_trigger"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            // Vinyl-ringed portrait
            Box(
              modifier = Modifier
                .size(80.dp)
                .clip(CircleShape)
                .border(
                  width = 2.5.dp,
                  brush = Brush.sweepGradient(
                    listOf(
                      MaterialTheme.colorScheme.primary,
                      MaterialTheme.colorScheme.secondary,
                      MaterialTheme.colorScheme.tertiary,
                      MaterialTheme.colorScheme.primary,
                    )
                  ),
                  shape = CircleShape,
                )
                .padding(4.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
              contentAlignment = Alignment.Center,
            ) {
              if (artist.imageUrl != null) {
                AsyncImage(
                  model = artist.imageUrl,
                  contentDescription = stringResource(R.string.artist_photo_cd, artist.name),
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.fillMaxSize(),
                )
              } else {
                Icon(
                  imageVector = Icons.Rounded.Album,
                  contentDescription = stringResource(R.string.artist_photo_cd, artist.name),
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(36.dp),
                )
              }
            }

            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = "CENTER OF ORBIT",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = artist.name,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
              Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                MetricPill(
                  icon = Icons.Rounded.People,
                  label = stringResource(R.string.fans_label_format, formatFanCount(artist.fanCount)),
                )
                if (artist.albumCount > 0) {
                  MetricPill(
                    icon = Icons.Rounded.Album,
                    label = stringResource(R.string.albums_label_format, artist.albumCount),
                  )
                }
              }
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Info,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.tertiary,
                  modifier = Modifier.size(13.dp),
                )
                Text(
                  text = stringResource(R.string.profile_tap_hint),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.tertiary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }

          // Primary CTA: Create YouTube Music Playlist from Band + Related Artists
          Button(
            onClick = onOpenYtmPlaylistBuilder,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.primary,
              contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("create_ytm_playlist_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.PlaylistPlay,
              contentDescription = null,
              modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = stringResource(R.string.create_ytm_playlist_cta),
              style = MaterialTheme.typography.labelLarge,
            )
          }

          // Top Tracks Preview Strip
          if (orbit.topTracks.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = stringResource(R.string.top_tracks_title).uppercase(),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.secondary,
                )
                Text(
                  text = stringResource(R.string.top_tracks_subtitle),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }

              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                orbit.topTracks.forEach { track ->
                  TrackPreviewPill(
                    track = track,
                    audioState = audioState,
                    onToggle = { onToggleTrack(track) },
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun MetricPill(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
    modifier = Modifier
      .clip(RoundedCornerShape(8.dp))
      .background(MaterialTheme.colorScheme.background.copy(alpha = 0.55f))
      .padding(horizontal = 8.dp, vertical = 4.dp),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.secondary,
      modifier = Modifier.size(13.dp),
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

@Composable
private fun TrackPreviewPill(
  track: Track,
  audioState: AudioPlaybackState,
  onToggle: () -> Unit,
) {
  val isSelected = audioState.currentTrack?.id == track.id
  val isPlaying = isSelected && audioState.isPlaying
  val isBuffering = isSelected && audioState.isBuffering
  val hasPreview = !track.previewUrl.isNullOrBlank()

  val containerColor = if (isSelected) {
    MaterialTheme.colorScheme.primaryContainer
  } else {
    MaterialTheme.colorScheme.background.copy(alpha = 0.65f)
  }

  val borderColor = if (isSelected) {
    MaterialTheme.colorScheme.primary
  } else {
    MaterialTheme.colorScheme.outlineVariant
  }

  Row(
    modifier = Modifier
      .width(210.dp)
      .heightIn(min = 56.dp)
      .clip(RoundedCornerShape(14.dp))
      .background(containerColor)
      .border(1.dp, borderColor, RoundedCornerShape(14.dp))
      .clickable(enabled = hasPreview, onClick = onToggle)
      .padding(8.dp)
      .testTag("track_preview_${track.id}"),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Box(
      modifier = Modifier
        .size(40.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
      contentAlignment = Alignment.Center,
    ) {
      if (track.coverUrl != null) {
        AsyncImage(
          model = track.coverUrl,
          contentDescription = stringResource(R.string.album_art_cd, track.albumTitle),
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
      }
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Black.copy(alpha = 0.42f)),
        contentAlignment = Alignment.Center,
      ) {
        when {
          isBuffering -> {
            CircularProgressIndicator(
              modifier = Modifier.size(18.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.primary,
            )
          }
          isPlaying -> {
            Icon(
              imageVector = Icons.Rounded.Pause,
              contentDescription = stringResource(R.string.audio_pause_cd),
              tint = Color.White,
              modifier = Modifier.size(20.dp),
            )
          }
          else -> {
            Icon(
              imageVector = Icons.Rounded.PlayArrow,
              contentDescription = stringResource(R.string.audio_play_cd),
              tint = if (hasPreview) Color.White else Color.White.copy(alpha = 0.4f),
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }
    }

    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        if (isPlaying) {
          Icon(
            imageVector = Icons.Rounded.GraphicEq,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(14.dp),
          )
        }
        Text(
          text = track.title,
          style = MaterialTheme.typography.titleSmall,
          color = if (isSelected) {
            MaterialTheme.colorScheme.onPrimaryContainer
          } else {
            MaterialTheme.colorScheme.onSurface
          },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Text(
        text = if (hasPreview) {
          formatDuration(track.durationSeconds)
        } else {
          stringResource(R.string.audio_no_preview)
        },
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
    }
  }
}
