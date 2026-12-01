package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.audio.AudioPlaybackState
import com.example.data.PlaylistStyle
import com.example.data.Track
import com.example.data.YtmPlaylistEntry
import com.example.ui.YtmModalStage
import com.example.ui.YtmPlaylistSheetState
import com.example.ui.theme.VibeChillAccent
import com.example.ui.theme.VibeChillText
import com.example.ui.theme.VibeDeepCutsAccent
import com.example.ui.theme.VibeDeepCutsText
import com.example.ui.theme.VibeFocusAccent
import com.example.ui.theme.VibeFocusText
import com.example.ui.theme.VibeHighEnergyAccent
import com.example.ui.theme.VibeHighEnergyText
import com.example.ui.theme.VibeLiveAccent
import com.example.ui.theme.VibeLiveText
import kotlinx.coroutines.delay

private data class VibePalette(
  val accent: Color,
  val activeBg: Color,
  val activeBorder: Color,
  val activeText: Color,
)

private fun vibePaletteFor(style: PlaylistStyle): VibePalette = when (style) {
  PlaylistStyle.DEEP_CUTS -> VibePalette(
    accent = VibeDeepCutsAccent,
    activeBg = VibeDeepCutsAccent.copy(alpha = 0.12f),
    activeBorder = VibeDeepCutsAccent.copy(alpha = 0.72f),
    activeText = VibeDeepCutsText,
  )
  PlaylistStyle.HIGH_ENERGY -> VibePalette(
    accent = VibeHighEnergyAccent,
    activeBg = VibeHighEnergyAccent.copy(alpha = 0.14f),
    activeBorder = VibeHighEnergyAccent.copy(alpha = 0.78f),
    activeText = VibeHighEnergyText,
  )
  PlaylistStyle.FOCUS -> VibePalette(
    accent = VibeFocusAccent,
    activeBg = VibeFocusAccent.copy(alpha = 0.14f),
    activeBorder = VibeFocusAccent.copy(alpha = 0.78f),
    activeText = VibeFocusText,
  )
  PlaylistStyle.LIVE -> VibePalette(
    accent = VibeLiveAccent,
    activeBg = VibeLiveAccent.copy(alpha = 0.14f),
    activeBorder = VibeLiveAccent.copy(alpha = 0.78f),
    activeText = VibeLiveText,
  )
  PlaylistStyle.CHILL -> VibePalette(
    accent = VibeChillAccent,
    activeBg = VibeChillAccent.copy(alpha = 0.12f),
    activeBorder = VibeChillAccent.copy(alpha = 0.75f),
    activeText = VibeChillText,
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YtmPlaylistBuilderSheet(
  sheetState: YtmPlaylistSheetState,
  audioState: AudioPlaybackState,
  onDismiss: () -> Unit,
  onSelectStyle: (PlaylistStyle) -> Unit,
  onSelectScope: (Boolean) -> Unit,
  onTitleChange: (String) -> Unit,
  onGeneratePlaylist: () -> Unit,
  onBackToOptions: () -> Unit,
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

  val activePalette = vibePaletteFor(sheetState.playlistStyle)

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
            .background(activePalette.activeBg)
            .border(1.dp, activePalette.activeBorder, CircleShape),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.PlaylistPlay,
            contentDescription = null,
            tint = activePalette.accent,
            modifier = Modifier.size(26.dp),
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = when (sheetState.stage) {
              YtmModalStage.CONFIGURE -> stringResource(R.string.ytm_options_title)
              else -> stringResource(R.string.ytm_builder_title)
            },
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

      when (sheetState.stage) {
        YtmModalStage.CONFIGURE -> {
          PlaylistConfigureStage(
            sheetState = sheetState,
            onSelectStyle = onSelectStyle,
            onSelectScope = onSelectScope,
            onTitleChange = onTitleChange,
            onGeneratePlaylist = onGeneratePlaylist,
          )
        }

        YtmModalStage.LOADING -> {
          PlaylistLoadingStage(
            sheetState = sheetState,
            palette = activePalette,
            onBackToOptions = onBackToOptions,
          )
        }

        YtmModalStage.READY -> {
          PlaylistReadyStage(
            sheetState = sheetState,
            palette = activePalette,
            audioState = audioState,
            copiedRecently = copiedRecently,
            onTitleChange = onTitleChange,
            onBackToOptions = onBackToOptions,
            onRetryGenerate = onGeneratePlaylist,
            onShuffleMix = onShuffleMix,
            onToggleEntry = onToggleEntry,
            onToggleTrackPreview = onToggleTrackPreview,
            onOpenTrackInYtm = onOpenTrackInYtm,
            onLaunchPlaylist = onLaunchPlaylist,
            onCopyTracklist = {
              onCopyTracklist()
              copiedRecently = true
            },
            onShareTracklist = onShareTracklist,
          )
        }
      }
    }
  }
}

@Composable
private fun PlaylistConfigureStage(
  sheetState: YtmPlaylistSheetState,
  onSelectStyle: (PlaylistStyle) -> Unit,
  onSelectScope: (Boolean) -> Unit,
  onTitleChange: (String) -> Unit,
  onGeneratePlaylist: () -> Unit,
) {
  val scrollState = rememberScrollState()

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .verticalScroll(scrollState)
      .testTag("ytm_configure_stage"),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    // Step 01 — CHOOSE PLAYLIST VIBE
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .selectableGroup(),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      StepHeader(stepNumber = "01", title = stringResource(R.string.ytm_step_vibe))
      PlaylistStyle.entries.forEach { style ->
        val selected = sheetState.playlistStyle == style
        val palette = vibePaletteFor(style)
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = if (selected) palette.activeBg else MaterialTheme.colorScheme.surfaceContainer,
          modifier = Modifier
            .fillMaxWidth()
            .border(
              width = 1.dp,
              color = if (selected) palette.activeBorder else MaterialTheme.colorScheme.outlineVariant,
              shape = RoundedCornerShape(14.dp),
            )
            .clip(RoundedCornerShape(14.dp))
            .selectable(
              selected = selected,
              onClick = { onSelectStyle(style) },
              role = Role.RadioButton,
            )
            .testTag("ytm_vibe_${style.id}"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            RadioButton(
              selected = selected,
              onClick = null,
              colors = RadioButtonDefaults.colors(
                selectedColor = palette.accent,
                unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant,
              ),
            )
            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = style.label,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = if (selected) palette.activeText else MaterialTheme.colorScheme.onSurface,
                )
                Surface(
                  shape = RoundedCornerShape(999.dp),
                  color = palette.activeBg,
                  modifier = Modifier.border(0.75.dp, palette.activeBorder, RoundedCornerShape(999.dp)),
                ) {
                  Text(
                    text = style.badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.activeText,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                  )
                }
              }
              Text(
                text = style.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }

    // Step 02 — ARTIST ORBIT SCOPE
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .selectableGroup(),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      StepHeader(stepNumber = "02", title = stringResource(R.string.ytm_step_scope))
      BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val stackVertically = maxWidth < 380.dp
        if (stackVertically) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ScopeOptionCard(
              selected = !sheetState.includesSecondOrder,
              title = stringResource(R.string.ytm_scope_simple_title),
              subtitle = stringResource(R.string.ytm_scope_simple_desc, sheetState.seedArtistName),
              accent = MaterialTheme.colorScheme.secondary,
              onClick = { onSelectScope(false) },
              tag = "ytm_scope_simple",
              modifier = Modifier.fillMaxWidth(),
            )
            ScopeOptionCard(
              selected = sheetState.includesSecondOrder,
              title = stringResource(R.string.ytm_scope_extended_title),
              subtitle = stringResource(R.string.ytm_scope_extended_desc),
              accent = MaterialTheme.colorScheme.tertiary,
              onClick = { onSelectScope(true) },
              tag = "ytm_scope_extended",
              modifier = Modifier.fillMaxWidth(),
            )
          }
        } else {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            ScopeOptionCard(
              selected = !sheetState.includesSecondOrder,
              title = stringResource(R.string.ytm_scope_simple_title),
              subtitle = stringResource(R.string.ytm_scope_simple_desc, sheetState.seedArtistName),
              accent = MaterialTheme.colorScheme.secondary,
              onClick = { onSelectScope(false) },
              tag = "ytm_scope_simple",
              modifier = Modifier.weight(1f),
            )
            ScopeOptionCard(
              selected = sheetState.includesSecondOrder,
              title = stringResource(R.string.ytm_scope_extended_title),
              subtitle = stringResource(R.string.ytm_scope_extended_desc),
              accent = MaterialTheme.colorScheme.tertiary,
              onClick = { onSelectScope(true) },
              tag = "ytm_scope_extended",
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    }

    // Step 03 — PLAYLIST TITLE
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      StepHeader(stepNumber = "03", title = stringResource(R.string.ytm_step_title))
      OutlinedTextField(
        value = sheetState.playlistTitle,
        onValueChange = onTitleChange,
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
          focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
          unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
          focusedBorderColor = MaterialTheme.colorScheme.primary,
          unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("ytm_configure_title_input"),
      )
    }

    // Primary Generate CTA
    Button(
      onClick = onGeneratePlaylist,
      shape = RoundedCornerShape(16.dp),
      colors = ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
      ),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 52.dp)
        .testTag("ytm_generate_button"),
    ) {
      Icon(
        imageVector = Icons.Rounded.PlayArrow,
        contentDescription = null,
        modifier = Modifier.size(20.dp),
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = stringResource(R.string.ytm_generate_cta, sheetState.playlistStyle.label),
        style = MaterialTheme.typography.labelLarge,
      )
    }
  }
}

@Composable
private fun StepHeader(
  stepNumber: String,
  title: String,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(6.dp),
      color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
      Text(
        text = stepNumber,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
      )
    }
    Text(
      text = title,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.secondary,
    )
  }
}

@Composable
private fun ScopeOptionCard(
  selected: Boolean,
  title: String,
  subtitle: String,
  accent: Color,
  onClick: () -> Unit,
  tag: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = if (selected) accent.copy(alpha = 0.13f) else MaterialTheme.colorScheme.surfaceContainer,
    modifier = modifier
      .border(
        width = 1.dp,
        color = if (selected) accent.copy(alpha = 0.75f) else MaterialTheme.colorScheme.outlineVariant,
        shape = RoundedCornerShape(14.dp),
      )
      .clip(RoundedCornerShape(14.dp))
      .selectable(
        selected = selected,
        onClick = onClick,
        role = Role.RadioButton,
      )
      .testTag(tag),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      RadioButton(
        selected = selected,
        onClick = null,
        colors = RadioButtonDefaults.colors(
          selectedColor = accent,
          unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun PlaylistLoadingStage(
  sheetState: YtmPlaylistSheetState,
  palette: VibePalette,
  onBackToOptions: () -> Unit,
) {
  val infiniteTransition = rememberInfiniteTransition(label = "playlist_vinyl_spin")
  val rotation by infiniteTransition.animateFloat(
    initialValue = 0f,
    targetValue = 360f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 1900, easing = LinearEasing)
    ),
    label = "playlist_vinyl_rotation",
  )

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 28.dp)
      .testTag("ytm_loading_stage"),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Box(
      modifier = Modifier
        .size(68.dp)
        .rotate(rotation)
        .clip(CircleShape)
        .background(
          Brush.sweepGradient(
            listOf(
              palette.accent,
              MaterialTheme.colorScheme.primary,
              MaterialTheme.colorScheme.surfaceContainerHigh,
            )
          )
        )
        .padding(5.dp)
        .clip(CircleShape)
        .background(MaterialTheme.colorScheme.surface),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Rounded.Album,
        contentDescription = null,
        tint = palette.accent,
        modifier = Modifier.size(30.dp),
      )
    }

    Text(
      text = if (sheetState.includesSecondOrder) {
        stringResource(R.string.ytm_curating_extended, sheetState.playlistStyle.label.lowercase())
      } else {
        stringResource(R.string.ytm_curating_simple, sheetState.playlistStyle.label.lowercase())
      },
      style = MaterialTheme.typography.titleMedium,
      color = MaterialTheme.colorScheme.onSurface,
      textAlign = TextAlign.Center,
    )

    OutlinedButton(
      onClick = onBackToOptions,
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier
        .heightIn(min = 48.dp)
        .testTag("ytm_loading_change_options_button"),
    ) {
      Icon(
        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
        contentDescription = null,
        modifier = Modifier.size(16.dp),
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = stringResource(R.string.ytm_change_options_cta),
        style = MaterialTheme.typography.labelLarge,
      )
    }
  }
}

@Composable
private fun PlaylistReadyStage(
  sheetState: YtmPlaylistSheetState,
  palette: VibePalette,
  audioState: AudioPlaybackState,
  copiedRecently: Boolean,
  onTitleChange: (String) -> Unit,
  onBackToOptions: () -> Unit,
  onRetryGenerate: () -> Unit,
  onShuffleMix: () -> Unit,
  onToggleEntry: (Long) -> Unit,
  onToggleTrackPreview: (Track) -> Unit,
  onOpenTrackInYtm: (YtmPlaylistEntry) -> Unit,
  onLaunchPlaylist: () -> Unit,
  onCopyTracklist: () -> Unit,
  onShareTracklist: () -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("ytm_ready_stage"),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Editable Playlist Title + Options / Fresh Vibe Controls
    OutlinedTextField(
      value = sheetState.playlistTitle,
      onValueChange = onTitleChange,
      label = { Text(stringResource(R.string.ytm_playlist_name_label)) },
      singleLine = true,
      shape = RoundedCornerShape(14.dp),
      colors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        focusedBorderColor = palette.accent,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
      ),
      modifier = Modifier
        .fillMaxWidth()
        .testTag("ytm_playlist_title_input"),
    )

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      OutlinedButton(
        onClick = onBackToOptions,
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        modifier = Modifier
          .heightIn(min = 44.dp)
          .testTag("ytm_options_back_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
          contentDescription = null,
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
          text = stringResource(R.string.ytm_options_back_cta),
          style = MaterialTheme.typography.labelLarge,
        )
      }

      TextButton(
        onClick = onShuffleMix,
        enabled = !sheetState.isBuildingTracks,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        modifier = Modifier
          .heightIn(min = 44.dp)
          .testTag("ytm_shuffle_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Shuffle,
          contentDescription = null,
          tint = palette.accent,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
          text = stringResource(R.string.ytm_fresh_vibe_cta, sheetState.playlistStyle.label),
          style = MaterialTheme.typography.labelLarge,
          color = palette.accent,
        )
      }
    }

    if (sheetState.errorMessage != null) {
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f), RoundedCornerShape(16.dp)),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text(
            text = sheetState.errorMessage,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
              onClick = onBackToOptions,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp),
            ) {
              Text(stringResource(R.string.ytm_change_options_cta))
            }
            Button(
              onClick = onRetryGenerate,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(stringResource(R.string.error_retry))
            }
          }
        }
      }
      return
    }

    // Stats & Progress Bar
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
            R.string.ytm_vibe_matching_progress,
            sheetState.playlistStyle.label,
            matchedCount,
            sheetState.totalCount,
          ),
          style = MaterialTheme.typography.labelMedium,
          color = palette.activeText,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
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
          color = palette.accent,
          trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
      }
    }

    // Scrollable Tracklist (max ~360dp height)
    LazyColumn(
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(max = 360.dp)
        .testTag("ytm_tracklist"),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items(
        items = sheetState.entries,
        key = { it.track.id },
      ) { entry ->
        YtmPlaylistEntryRow(
          entry = entry,
          palette = palette,
          audioState = audioState,
          onToggleSelect = { onToggleEntry(entry.track.id) },
          onTogglePreview = { onToggleTrackPreview(entry.track) },
          onOpenTrackInYtm = { onOpenTrackInYtm(entry) },
        )
      }
    }

    // Primary CTA: Open Playlist in YouTube Music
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
        onClick = onCopyTracklist,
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

@Composable
private fun YtmPlaylistEntryRow(
  entry: YtmPlaylistEntry,
  palette: VibePalette,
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
        .padding(horizontal = 6.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Checkbox(
        checked = entry.isSelected,
        onCheckedChange = { onToggleSelect() },
        colors = CheckboxDefaults.colors(
          checkedColor = palette.accent,
          checkmarkColor = MaterialTheme.colorScheme.onPrimary,
        ),
      )

      // 40dp Album Cover + 30s audio preview trigger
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
        } else {
          Icon(
            imageVector = Icons.Rounded.Album,
            contentDescription = null,
            tint = palette.accent.copy(alpha = 0.7f),
            modifier = Modifier.size(20.dp),
          )
        }
        if (hasPreview) {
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
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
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
            modifier = Modifier.weight(1f, fill = false),
          )
          // Vibe Pill Style Badge
          Surface(
            shape = RoundedCornerShape(999.dp),
            color = palette.activeBg,
            modifier = Modifier.border(0.75.dp, palette.activeBorder, RoundedCornerShape(999.dp)),
          ) {
            Text(
              text = entry.styleBadge,
              style = MaterialTheme.typography.labelSmall,
              color = palette.activeText,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
            )
          }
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
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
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

        val subLine = listOfNotNull(
          entry.track.albumTitle.takeIf { it.isNotBlank() },
          entry.cutReason.takeIf { it.isNotBlank() },
        ).joinToString(" - ")
        if (subLine.isNotBlank()) {
          Text(
            text = subLine,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      IconButton(
        onClick = onOpenTrackInYtm,
        modifier = Modifier.size(48.dp),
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
