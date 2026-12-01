package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.audio.AudioPlaybackState
import com.example.data.Track
import com.example.data.YtmPlaylistEntry
import com.example.ui.YtmPlaylistSheetState
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YtmPlaylistBuilderSheet(
  sheetState: YtmPlaylistSheetState,
  audioState: AudioPlaybackState,
  onDismiss: () -> Unit,
  onTitleChange: (String) -> Unit,
  onToggleEntry: (Long) -> Unit,
  onShuffleMix: () -> Unit,
  onToggleTrackPreview: (Track) -> Unit,
  onOpenTrackInYtm: (YtmPlaylistEntry) -> Unit,
  onLaunchPlaylist: () -> Unit,
  onCopyTracklist: () -> Unit,
  onShareTracklist: () -> Unit,
) {
  if (!sheetState.isOpen) return

  val modalState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var copiedRecently by remember { mutableStateOf(false) }

  LaunchedEffect(copiedRecently) {
    if (copiedRecently) {
      delay(2200)
      copiedRecently = false
    }
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = modalState,
    containerColor = MaterialTheme.colorScheme.surface,
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    modifier = Modifier.testTag("ytm_playlist_builder_sheet"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 20.dp)
        .padding(bottom = 20.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Sheet Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.PlaylistPlay,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(26.dp),
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(R.string.ytm_builder_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = stringResource(
              if (sheetState.includesSecondOrder) {
                R.string.ytm_builder_subtitle_extended
              } else {
                R.string.ytm_builder_subtitle
              },
              sheetState.seedArtistName,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = if (sheetState.includesSecondOrder) {
              MaterialTheme.colorScheme.tertiary
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier
            .size(48.dp)
            .testTag("ytm_close_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.close_sheet_cd),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      // Editable Playlist Title + Fresh Mix shuffle action
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = sheetState.playlistTitle,
          onValueChange = onTitleChange,
          label = { Text(stringResource(R.string.ytm_playlist_name_label)) },
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
          ),
          modifier = Modifier
            .weight(1f)
            .testTag("ytm_playlist_title_input"),
        )

        TextButton(
          onClick = onShuffleMix,
          enabled = !sheetState.isBuildingTracks,
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("ytm_shuffle_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Shuffle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = stringResource(R.string.ytm_shuffle_cta),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.secondary,
          )
        }
      }

      // Status / Progress bar
      if (sheetState.isBuildingTracks) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          CircularProgressIndicator(
            modifier = Modifier.size(22.dp),
            strokeWidth = 2.5.dp,
            color = MaterialTheme.colorScheme.primary,
          )
          Spacer(modifier = Modifier.width(12.dp))
          Text(
            text = stringResource(
              if (sheetState.includesSecondOrder) {
                R.string.ytm_collecting_tracks_extended
              } else {
                R.string.ytm_collecting_tracks
              }
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      } else if (sheetState.errorMessage != null) {
        Text(
          text = sheetState.errorMessage,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.error,
          modifier = Modifier.padding(vertical = 12.dp),
        )
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          val matchedCount = sheetState.entries.count { it.videoId != null }
          val progress = if (sheetState.totalCount > 0) {
            sheetState.resolvedCount.toFloat() / sheetState.totalCount.toFloat()
          } else {
            1f
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = stringResource(
                R.string.ytm_matching_progress,
                matchedCount,
                sheetState.totalCount,
              ),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.tertiary,
            )
            Text(
              text = "${sheetState.selectedEntries.size} selected",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (sheetState.isStillResolving) {
            LinearProgressIndicator(
              progress = { progress },
              modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp)),
              color = MaterialTheme.colorScheme.primary,
              trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            )
          }
        }

        // Tracklist
        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 340.dp)
            .testTag("ytm_tracklist"),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(
            items = sheetState.entries,
            key = { it.track.id },
          ) { entry ->
            YtmPlaylistEntryRow(
              entry = entry,
              audioState = audioState,
              onToggleSelect = { onToggleEntry(entry.track.id) },
              onTogglePreview = { onToggleTrackPreview(entry.track) },
              onOpenTrackInYtm = { onOpenTrackInYtm(entry) },
            )
          }
        }

        // Primary CTA: Launch Playlist in YouTube Music
        Button(
          onClick = onLaunchPlaylist,
          enabled = sheetState.selectedEntries.isNotEmpty() && !sheetState.isPreparingLaunch,
          shape = RoundedCornerShape(16.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag("ytm_launch_playlist_button"),
        ) {
          if (sheetState.isPreparingLaunch) {
            CircularProgressIndicator(
              modifier = Modifier.size(20.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
          } else {
            Icon(
              imageVector = Icons.Rounded.PlaylistPlay,
              contentDescription = null,
              modifier = Modifier.size(22.dp),
            )
          }
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = stringResource(R.string.ytm_open_playlist_cta),
            style = MaterialTheme.typography.labelLarge,
          )
        }

        // Secondary Export Actions (Copy & Share)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedButton(
            onClick = {
              onCopyTracklist()
              copiedRecently = true
            },
            enabled = sheetState.selectedEntries.isNotEmpty(),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("ytm_copy_button"),
          ) {
            Icon(
              imageVector = if (copiedRecently) Icons.Rounded.CheckCircle else Icons.Rounded.ContentCopy,
              contentDescription = null,
              tint = if (copiedRecently) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = if (copiedRecently) {
                stringResource(R.string.ytm_copied_feedback)
              } else {
                stringResource(R.string.ytm_copy_links_cta)
              },
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          OutlinedButton(
            onClick = onShareTracklist,
            enabled = sheetState.selectedEntries.isNotEmpty(),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("ytm_share_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Share,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = stringResource(R.string.ytm_share_cta),
              style = MaterialTheme.typography.labelLarge,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun YtmPlaylistEntryRow(
  entry: YtmPlaylistEntry,
  audioState: AudioPlaybackState,
  onToggleSelect: () -> Unit,
  onTogglePreview: () -> Unit,
  onOpenTrackInYtm: () -> Unit,
) {
  val isSelectedAudio = audioState.currentTrack?.id == entry.track.id
  val isPlaying = isSelectedAudio && audioState.isPlaying
  val hasPreview = !entry.track.previewUrl.isNullOrBlank()

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = if (entry.isSelected) {
      MaterialTheme.colorScheme.surfaceContainer
    } else {
      MaterialTheme.colorScheme.surfaceContainerLowest
    },
    modifier = Modifier
      .fillMaxWidth()
      .border(
        width = 1.dp,
        color = if (entry.isSelected) {
          MaterialTheme.colorScheme.outlineVariant
        } else {
          MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
        },
        shape = RoundedCornerShape(14.dp),
      )
      .testTag("ytm_entry_${entry.track.id}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 6.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Checkbox(
        checked = entry.isSelected,
        onCheckedChange = { onToggleSelect() },
        colors = CheckboxDefaults.colors(
          checkedColor = MaterialTheme.colorScheme.primary,
          checkmarkColor = MaterialTheme.colorScheme.onPrimary,
        ),
      )

      // Album cover + 30s audio preview trigger
      Box(
        modifier = Modifier
          .size(40.dp)
          .clip(RoundedCornerShape(8.dp))
          .background(MaterialTheme.colorScheme.surfaceContainerHigh)
          .clickable(enabled = hasPreview, onClick = onTogglePreview),
        contentAlignment = Alignment.Center,
      ) {
        if (entry.track.coverUrl != null) {
          AsyncImage(
            model = entry.track.coverUrl,
            contentDescription = stringResource(R.string.album_art_cd, entry.track.albumTitle),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        }
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.36f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = if (isPlaying) {
              stringResource(R.string.audio_pause_cd)
            } else {
              stringResource(R.string.audio_play_cd)
            },
            tint = Color.White,
            modifier = Modifier.size(18.dp),
          )
        }
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = entry.track.title,
          style = MaterialTheme.typography.titleSmall,
          color = if (entry.isSelected) {
            MaterialTheme.colorScheme.onSurface
          } else {
            MaterialTheme.colorScheme.onSurfaceVariant
          },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (entry.orbitOrder == 2) {
            Surface(
              shape = RoundedCornerShape(6.dp),
              color = MaterialTheme.colorScheme.tertiaryContainer,
            ) {
              Text(
                text = "2ND",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
              )
            }
          }
          Text(
            text = entry.track.artistName,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          val badgeText = when {
            entry.isResolving -> stringResource(R.string.ytm_matching_badge)
            entry.videoId != null -> stringResource(R.string.ytm_matched_badge)
            else -> stringResource(R.string.ytm_search_badge)
          }
          val badgeColor = when {
            entry.isResolving -> MaterialTheme.colorScheme.secondary
            entry.videoId != null -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
          }
          Text(
            text = "· $badgeText",
            style = MaterialTheme.typography.labelSmall,
            color = badgeColor,
            maxLines = 1,
          )
        }
      }

      IconButton(
        onClick = onOpenTrackInYtm,
        modifier = Modifier.size(44.dp),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
          contentDescription = stringResource(R.string.ytm_open_track_cd, entry.track.title),
          tint = if (entry.videoId != null) {
            MaterialTheme.colorScheme.primary
          } else {
            MaterialTheme.colorScheme.onSurfaceVariant
          },
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}
