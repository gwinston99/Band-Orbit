package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.audio.AudioPlaybackState
import com.example.data.Artist
import com.example.data.ArtistProfile
import com.example.data.Track
import com.example.data.formatDuration
import com.example.data.formatFanCount
import com.example.ui.ArtistProfileSheetState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistProfileSheet(
  sheetState: ArtistProfileSheetState,
  currentFocusedArtistId: Long?,
  audioState: AudioPlaybackState,
  onDismiss: () -> Unit,
  onExploreArtist: (Artist) -> Unit,
  onOpenInYouTubeMusic: (Artist) -> Unit,
  onToggleTrack: (Track) -> Unit,
  onRetry: (Artist) -> Unit,
) {
  if (sheetState is ArtistProfileSheetState.Closed) return

  val modalState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = modalState,
    containerColor = MaterialTheme.colorScheme.surface,
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    modifier = Modifier.testTag("artist_profile_sheet"),
  ) {
    when (sheetState) {
      is ArtistProfileSheetState.Loading -> {
        ProfileLoadingBody(
          artist = sheetState.artist,
          onDismiss = onDismiss,
        )
      }

      is ArtistProfileSheetState.Error -> {
        ProfileErrorBody(
          artist = sheetState.artist,
          message = sheetState.message,
          onRetry = { onRetry(sheetState.artist) },
          onDismiss = onDismiss,
        )
      }

      is ArtistProfileSheetState.Loaded -> {
        ProfileLoadedBody(
          profile = sheetState.profile,
          isAlreadyFocused = sheetState.profile.artist.id == currentFocusedArtistId,
          audioState = audioState,
          onDismiss = onDismiss,
          onExploreArtist = onExploreArtist,
          onOpenInYouTubeMusic = onOpenInYouTubeMusic,
          onToggleTrack = onToggleTrack,
        )
      }

      ArtistProfileSheetState.Closed -> Unit
    }
  }
}

@Composable
private fun ProfileLoadingBody(
  artist: Artist,
  onDismiss: () -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .navigationBarsPadding()
      .padding(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(18.dp),
  ) {
    ProfileHeaderRow(
      artist = artist,
      origin = null,
      formedYear = null,
      onDismiss = onDismiss,
    )
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 28.dp),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      CircularProgressIndicator(
        modifier = Modifier.size(24.dp),
        strokeWidth = 2.5.dp,
        color = MaterialTheme.colorScheme.primary,
      )
      Spacer(modifier = Modifier.width(12.dp))
      Text(
        text = stringResource(R.string.profile_loading),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun ProfileErrorBody(
  artist: Artist,
  message: String,
  onRetry: () -> Unit,
  onDismiss: () -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .navigationBarsPadding()
      .padding(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    ProfileHeaderRow(
      artist = artist,
      origin = null,
      formedYear = null,
      onDismiss = onDismiss,
    )
    Icon(
      imageVector = Icons.Rounded.ErrorOutline,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.error,
      modifier = Modifier.size(36.dp),
    )
    Text(
      text = message,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Button(
      onClick = onRetry,
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier.heightIn(min = 48.dp),
    ) {
      Text(text = stringResource(R.string.error_retry))
    }
    Spacer(modifier = Modifier.height(8.dp))
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileLoadedBody(
  profile: ArtistProfile,
  isAlreadyFocused: Boolean,
  audioState: AudioPlaybackState,
  onDismiss: () -> Unit,
  onExploreArtist: (Artist) -> Unit,
  onOpenInYouTubeMusic: (Artist) -> Unit,
  onToggleTrack: (Track) -> Unit,
) {
  var showFullBio by remember(profile.artist.id) { mutableStateOf(false) }
  val hasLongerBio = profile.fullBio != null &&
    profile.briefBio != null &&
    profile.fullBio.length > profile.briefBio.length + 25

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .navigationBarsPadding()
      .padding(horizontal = 20.dp)
      .padding(bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(18.dp),
  ) {
    ProfileHeaderRow(
      artist = profile.artist,
      origin = profile.origin,
      formedYear = profile.formedYear,
      onDismiss = onDismiss,
    )

    // Genres, Moods, and Styles Tag Sections
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = MaterialTheme.colorScheme.surfaceContainer,
      modifier = Modifier
        .fillMaxWidth()
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
        .testTag("profile_tags_card"),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        ProfileTagGroup(
          label = stringResource(R.string.profile_genres_label),
          icon = Icons.Rounded.MusicNote,
          tags = profile.genres,
          accentColor = MaterialTheme.colorScheme.primary,
          containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
          contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
          tagPrefix = "profile_genre",
        )
        ProfileTagGroup(
          label = stringResource(R.string.profile_moods_label),
          icon = Icons.Rounded.Mood,
          tags = profile.moods,
          accentColor = MaterialTheme.colorScheme.tertiary,
          containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.75f),
          contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
          tagPrefix = "profile_mood",
        )
        ProfileTagGroup(
          label = stringResource(R.string.profile_styles_label),
          icon = Icons.Rounded.Style,
          tags = profile.styles,
          accentColor = MaterialTheme.colorScheme.secondary,
          containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
          contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
          tagPrefix = "profile_style",
        )
      }
    }

    // Brief Profile / Biography
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.AutoAwesome,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.secondary,
          modifier = Modifier.size(15.dp),
        )
        Text(
          text = stringResource(R.string.profile_bio_label),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.secondary,
        )
      }

      val displayedBio = if (showFullBio) {
        profile.fullBio
      } else {
        profile.briefBio
      }

      Text(
        text = displayedBio ?: stringResource(R.string.profile_no_bio, profile.artist.name),
        style = MaterialTheme.typography.bodyLarge,
        color = if (displayedBio != null) {
          MaterialTheme.colorScheme.onSurface
        } else {
          MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = Modifier.testTag("profile_bio_text"),
      )

      if (hasLongerBio) {
        TextButton(
          onClick = { showFullBio = !showFullBio },
          contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
          modifier = Modifier.testTag("profile_bio_toggle"),
        ) {
          Text(
            text = if (showFullBio) {
              stringResource(R.string.profile_show_less)
            } else {
              stringResource(R.string.profile_read_more)
            },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }
    }

    // Top Tracks preview inside profile
    if (profile.topTracks.isNotEmpty()) {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = stringResource(R.string.top_tracks_title).uppercase(),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          profile.topTracks.take(4).forEach { track ->
            ProfileTrackRow(
              track = track,
              audioState = audioState,
              onToggle = { onToggleTrack(track) },
            )
          }
        }
      }
    }

    // Bottom Actions
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      if (!isAlreadyFocused) {
        Button(
          onClick = { onExploreArtist(profile.artist) },
          shape = RoundedCornerShape(16.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 50.dp)
            .testTag("profile_explore_orbit_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Hub,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = stringResource(R.string.profile_explore_related_cta),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      OutlinedButton(
        onClick = { onOpenInYouTubeMusic(profile.artist) },
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
          .then(if (isAlreadyFocused) Modifier.fillMaxWidth() else Modifier)
          .heightIn(min = 50.dp)
          .testTag("profile_open_ytm_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
          contentDescription = null,
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = stringResource(R.string.profile_open_ytm_cta),
          style = MaterialTheme.typography.labelLarge,
        )
      }
    }
  }
}

@Composable
private fun ProfileHeaderRow(
  artist: Artist,
  origin: String?,
  formedYear: String?,
  onDismiss: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Box(
      modifier = Modifier
        .size(68.dp)
        .clip(CircleShape)
        .border(
          width = 2.dp,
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
        .padding(3.dp)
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
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(30.dp),
        )
      }
    }

    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(
        text = artist.name,
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      val subtitleParts = buildList {
        if (!origin.isNullOrBlank()) add(origin)
        if (!formedYear.isNullOrBlank()) add(stringResource(R.string.profile_est_format, formedYear))
      }
      if (subtitleParts.isNotEmpty()) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.LocationOn,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(14.dp),
          )
          Text(
            text = subtitleParts.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.People,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(13.dp),
        )
        Text(
          text = stringResource(R.string.fans_label_format, formatFanCount(artist.fanCount)),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    IconButton(
      onClick = onDismiss,
      modifier = Modifier
        .size(48.dp)
        .testTag("profile_close_button"),
    ) {
      Icon(
        imageVector = Icons.Rounded.Close,
        contentDescription = stringResource(R.string.close_sheet_cd),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileTagGroup(
  label: String,
  icon: ImageVector,
  tags: List<String>,
  accentColor: Color,
  containerColor: Color,
  contentColor: Color,
  tagPrefix: String,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = accentColor,
        modifier = Modifier.size(15.dp),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = accentColor,
      )
    }

    if (tags.isEmpty()) {
      Text(
        text = stringResource(R.string.profile_not_listed),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    } else {
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        tags.forEachIndexed { idx, tag ->
          Box(
            modifier = Modifier
              .clip(RoundedCornerShape(10.dp))
              .background(containerColor)
              .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
              .padding(horizontal = 10.dp, vertical = 6.dp)
              .testTag("${tagPrefix}_$idx"),
          ) {
            Text(
              text = tag,
              style = MaterialTheme.typography.labelLarge,
              color = contentColor,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ProfileTrackRow(
  track: Track,
  audioState: AudioPlaybackState,
  onToggle: () -> Unit,
) {
  val isSelected = audioState.currentTrack?.id == track.id
  val isPlaying = isSelected && audioState.isPlaying
  val isBuffering = isSelected && audioState.isBuffering
  val hasPreview = !track.previewUrl.isNullOrBlank()

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 52.dp)
      .clip(RoundedCornerShape(14.dp))
      .background(
        if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        else MaterialTheme.colorScheme.surfaceContainerLow
      )
      .clickable(enabled = hasPreview, onClick = onToggle)
      .padding(horizontal = 10.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Box(
      modifier = Modifier
        .size(36.dp)
        .clip(RoundedCornerShape(8.dp))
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
          .background(Color.Black.copy(alpha = 0.4f)),
        contentAlignment = Alignment.Center,
      ) {
        when {
          isBuffering -> CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary,
          )
          isPlaying -> Icon(
            imageVector = Icons.Rounded.Pause,
            contentDescription = stringResource(R.string.audio_pause_cd),
            tint = Color.White,
            modifier = Modifier.size(18.dp),
          )
          else -> Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = stringResource(R.string.audio_play_cd),
            tint = Color.White,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }

    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = track.title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (track.albumTitle.isNotBlank()) {
        Text(
          text = track.albumTitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    Text(
      text = formatDuration(track.durationSeconds),
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}
