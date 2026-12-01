package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.AsyncImage
import com.example.data.formatFanCount
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.audio.AudioPlaybackState
import com.example.data.Artist
import com.example.data.ArtistOrbitData
import com.example.data.SecondOrderOrbitData
import com.example.data.Track
import com.example.data.YtmPlaylistBuilderRepository
import com.example.ui.components.ArtistHeroSpotlight
import com.example.ui.components.ArtistProfileSheet
import com.example.ui.components.BandSearchHeader
import com.example.ui.components.MiniPreviewPlayer
import com.example.ui.components.OrbitDepthToggleBar
import com.example.ui.components.OrbitResearchSummaryCard
import com.example.ui.components.RelatedArtistCard
import com.example.ui.components.RelatedFilterBar
import com.example.ui.components.RelatedSectionHeader
import com.example.ui.components.SonicOrbitMap
import com.example.ui.components.YtmPlaylistBuilderSheet

@Composable
fun BandOrbitScreen(
  viewModel: BandOrbitViewModel = viewModel(),
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val audioState by viewModel.audioState.collectAsStateWithLifecycle()
  val context = LocalContext.current

  // Step back through sheets, exploration trail, or return home on Android system back
  BackHandler(
    enabled = uiState.screenState !is OrbitScreenState.Home ||
      uiState.profileSheet !is ArtistProfileSheetState.Closed ||
      uiState.ytmPlaylistSheet.isOpen
  ) {
    viewModel.stepBack()
  }

  val bottomPlayerPadding = if (audioState.currentTrack != null) 96.dp else 16.dp
  val currentFocusedArtistId = (uiState.screenState as? OrbitScreenState.Loaded)?.orbit?.artist?.id

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
  ) { _ ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            listOf(
              MaterialTheme.colorScheme.background,
              MaterialTheme.colorScheme.surface,
              MaterialTheme.colorScheme.background,
            )
          )
        )
        .statusBarsPadding(),
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        BandSearchHeader(
          query = uiState.query,
          onQueryChange = viewModel::onQueryChange,
          onClearQuery = viewModel::onClearQuery,
          onSubmitSearch = { viewModel.searchBand() },
          showBackHome = uiState.screenState !is OrbitScreenState.Home,
          onReturnHome = viewModel::returnHome,
          trail = uiState.trail,
          onTrailClick = viewModel::jumpToTrailIndex,
        )

        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
        ) {
          when (val state = uiState.screenState) {
            is OrbitScreenState.Home -> {
              HomeDiscoveryView(
                recentExplorations = uiState.recentExplorations,
                onRecentSelected = viewModel::openRecentExploration,
                onRemoveRecent = viewModel::removeRecentExploration,
                onClearRecents = viewModel::clearRecentExplorations,
                bottomPadding = bottomPlayerPadding,
              )
            }

            is OrbitScreenState.Loading -> {
              LoadingOrbitView(
                targetName = state.targetName,
                isSearch = state.isSearch,
              )
            }

            is OrbitScreenState.Loaded -> {
              OrbitLoadedContent(
                orbit = state.orbit,
                alternateMatches = state.alternateMatches,
                viewMode = uiState.viewMode,
                depthMode = uiState.depthMode,
                secondOrderData = uiState.secondOrderData,
                isLoadingSecondOrder = uiState.isLoadingSecondOrder,
                secondOrderError = uiState.secondOrderError,
                relatedFilter = uiState.relatedFilter,
                selectedOrbitNode = uiState.selectedOrbitNode,
                audioState = audioState,
                bottomPadding = bottomPlayerPadding,
                onViewModeChange = viewModel::onViewModeChange,
                onDepthModeChange = viewModel::onDepthModeChange,
                onRelatedFilterChange = viewModel::onRelatedFilterChange,
                onSelectOrbitNode = viewModel::onSelectOrbitNode,
                onOpenArtistProfile = viewModel::openArtistProfile,
                onOpenYtmPlaylistBuilder = { viewModel.openYtmPlaylistBuilder() },
                onExploreArtist = { viewModel.exploreArtist(it) },
                onSelectAlternate = { viewModel.exploreArtist(it, replaceCurrentInTrail = true) },
                onToggleTrack = viewModel::toggleTrackPreview,
              )
            }

            is OrbitScreenState.EmptySearch -> {
              EmptySearchView(
                query = state.query,
                recentExplorations = uiState.recentExplorations.take(6),
                onRecentSelected = viewModel::openRecentExploration,
              )
            }

            is OrbitScreenState.Error -> {
              ErrorStateView(
                message = state.message,
                onRetry = viewModel::retryLastAction,
              )
            }
          }
        }
      }

      // Docked 30-second Audio Preview Mini-Player
      MiniPreviewPlayer(
        audioState = audioState,
        onTogglePlay = viewModel::toggleTrackPreview,
        onStop = viewModel::stopTrackPreview,
        modifier = Modifier.align(Alignment.BottomCenter),
      )

      // Artist Brief Profile Bottom Sheet (Genres, Moods, Styles, Bio)
      ArtistProfileSheet(
        sheetState = uiState.profileSheet,
        currentFocusedArtistId = currentFocusedArtistId,
        audioState = audioState,
        onDismiss = viewModel::closeArtistProfile,
        onExploreArtist = { artist -> viewModel.exploreArtist(artist) },
        onOpenInYouTubeMusic = { artist ->
          openInYouTubeMusic(
            context = context,
            url = YtmPlaylistBuilderRepository.buildYouTubeMusicMixSearchUrl(artist.name),
          )
        },
        onToggleTrack = viewModel::toggleTrackPreview,
        onRetry = viewModel::openArtistProfile,
      )

      // 3-Stage YouTube Music Playlist Builder Bottom Sheet
      YtmPlaylistBuilderSheet(
        sheetState = uiState.ytmPlaylistSheet,
        audioState = audioState,
        onDismiss = viewModel::closeYtmPlaylistBuilder,
        onSelectStyle = viewModel::onSelectPlaylistStyle,
        onSelectScope = viewModel::onSelectPlaylistScope,
        onTitleChange = viewModel::onPlaylistTitleChange,
        onGeneratePlaylist = { viewModel.generateYtmPlaylist(isReshuffle = false) },
        onBackToOptions = viewModel::returnToPlaylistOptions,
        onToggleEntry = viewModel::togglePlaylistEntry,
        onShuffleMix = viewModel::shuffleYtmPlaylist,
        onToggleTrackPreview = viewModel::toggleTrackPreview,
        onOpenTrackInYtm = { entry ->
          openInYouTubeMusic(context = context, url = entry.youtubeMusicTrackUrl)
        },
        onLaunchPlaylist = {
          viewModel.prepareAndLaunchYtmPlaylist { ytmUrl ->
            openInYouTubeMusic(context = context, url = ytmUrl)
          }
        },
        onCopyTracklist = {
          val sheet = uiState.ytmPlaylistSheet
          val url = sheet.resolvedPlaylistUrl
            ?: YtmPlaylistBuilderRepository.buildPlaylistQueueUrl(
              entries = sheet.entries,
              fallbackArtistName = sheet.seedArtistName,
            )
          val text = YtmPlaylistBuilderRepository.formatShareableTracklist(
            playlistTitle = sheet.playlistTitle,
            style = sheet.playlistStyle,
            entries = sheet.entries,
            queueUrl = url,
          )
          val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
          clipboard?.setPrimaryClip(ClipData.newPlainText("YouTube Music Playlist", text))
        },
        onShareTracklist = {
          val sheet = uiState.ytmPlaylistSheet
          val url = sheet.resolvedPlaylistUrl
            ?: YtmPlaylistBuilderRepository.buildPlaylistQueueUrl(
              entries = sheet.entries,
              fallbackArtistName = sheet.seedArtistName,
            )
          val text = YtmPlaylistBuilderRepository.formatShareableTracklist(
            playlistTitle = sheet.playlistTitle,
            style = sheet.playlistStyle,
            entries = sheet.entries,
            queueUrl = url,
          )
          val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, sheet.playlistTitle)
            putExtra(Intent.EXTRA_TEXT, text)
          }
          runCatching {
            context.startActivity(Intent.createChooser(sendIntent, sheet.playlistTitle))
          }
        },
      )
    }
  }
}

private const val YOUTUBE_MUSIC_PACKAGE = "com.google.android.apps.youtube.music"

private fun openInYouTubeMusic(context: Context, url: String) {
  val uri = Uri.parse(url)
  // First target the YouTube Music Android app explicitly so links never hijack into regular YouTube
  val ytmAppIntent = Intent(Intent.ACTION_VIEW, uri).apply {
    setPackage(YOUTUBE_MUSIC_PACKAGE)
    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }
  val launchedApp = runCatching {
    context.startActivity(ytmAppIntent)
  }.isSuccess

  if (!launchedApp) {
    // Fallback to browser (still pointing at https://music.youtube.com/...)
    openExternalUrl(context, url)
  }
}

private fun openExternalUrl(context: Context, url: String) {
  if (!url.startsWith("http://") && !url.startsWith("https://")) return
  runCatching {
    val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(browserIntent)
  }
}

@Composable
private fun HomeDiscoveryView(
  recentExplorations: List<RecentExploration>,
  onRecentSelected: (RecentExploration) -> Unit,
  onRemoveRecent: (RecentExploration) -> Unit,
  onClearRecents: () -> Unit,
  bottomPadding: androidx.compose.ui.unit.Dp,
) {
  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val recentColumns = if (maxWidth >= 600.dp) 3 else 2

    Column(
      modifier = Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .navigationBarsPadding()
        .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomPadding),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 760.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
      ) {
        // Hero Artwork Card
        Surface(
          shape = RoundedCornerShape(24.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
          modifier = Modifier
            .fillMaxWidth()
            .border(
              width = 1.dp,
              color = MaterialTheme.colorScheme.outlineVariant,
              shape = RoundedCornerShape(24.dp),
            ),
        ) {
          Column(modifier = Modifier.fillMaxWidth()) {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
            ) {
              Image(
                painter = painterResource(id = R.drawable.img_hero_vinyl_1796123605806),
                contentDescription = stringResource(R.string.hero_art_cd),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
              )
              Box(
                modifier = Modifier
                  .fillMaxSize()
                  .background(
                    Brush.verticalGradient(
                      colorStops = arrayOf(
                        0.0f to Color.Transparent,
                        0.5f to Color.Transparent,
                        1.0f to MaterialTheme.colorScheme.surfaceContainer,
                      )
                    )
                  )
              )
            }

            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = stringResource(R.string.hero_title),
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = stringResource(R.string.hero_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        // Expanded Recent Explorations section
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("recent_explorations_section"),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = stringResource(R.string.recent_explorations_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.tertiary,
              )
              if (recentExplorations.isNotEmpty()) {
                Surface(
                  shape = RoundedCornerShape(8.dp),
                  color = MaterialTheme.colorScheme.tertiaryContainer,
                ) {
                  Text(
                    text = stringResource(R.string.recent_explorations_count, recentExplorations.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                  )
                }
              }
            }

            if (recentExplorations.isNotEmpty()) {
              TextButton(
                onClick = onClearRecents,
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("clear_recent_explorations_button"),
              ) {
                Text(
                  text = stringResource(R.string.recent_explorations_clear),
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }

          if (recentExplorations.isEmpty()) {
            Surface(
              shape = RoundedCornerShape(20.dp),
              color = MaterialTheme.colorScheme.surfaceContainer,
              modifier = Modifier
                .fillMaxWidth()
                .border(
                  width = 1.dp,
                  color = MaterialTheme.colorScheme.outlineVariant,
                  shape = RoundedCornerShape(20.dp),
                ),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
              ) {
                Box(
                  modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.tertiaryContainer),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Album,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(24.dp),
                  )
                }
                Column(
                  modifier = Modifier.weight(1f),
                  verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Text(
                    text = stringResource(R.string.recent_explorations_empty_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text = stringResource(R.string.recent_explorations_empty_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          } else {
            val rows = recentExplorations.chunked(recentColumns)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
              rows.forEach { rowItems ->
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  rowItems.forEach { item ->
                    RecentExplorationCard(
                      item = item,
                      onClick = { onRecentSelected(item) },
                      onRemove = { onRemoveRecent(item) },
                      modifier = Modifier.weight(1f),
                    )
                  }
                  repeat(recentColumns - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                  }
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
private fun RecentExplorationCard(
  item: RecentExploration,
  onClick: () -> Unit,
  onRemove: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val tagSlug = item.name.lowercase().replace(Regex("[^a-z0-9]+"), "_")
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier = modifier
      .heightIn(min = 72.dp)
      .border(
        width = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
        shape = RoundedCornerShape(18.dp),
      )
      .testTag("recent_band_$tagSlug"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Box(
        modifier = Modifier
          .size(46.dp)
          .clip(CircleShape)
          .background(MaterialTheme.colorScheme.surfaceContainer)
          .border(1.5.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f), CircleShape),
        contentAlignment = Alignment.Center,
      ) {
        if (item.imageUrl != null) {
          AsyncImage(
            model = item.imageUrl,
            contentDescription = stringResource(R.string.artist_photo_cd, item.name),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(20.dp),
          )
        }
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = item.name,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (item.fanCount > 0) {
          Text(
            text = stringResource(R.string.fans_label_format, formatFanCount(item.fanCount)),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      IconButton(
        onClick = onRemove,
        modifier = Modifier.size(36.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Close,
          contentDescription = stringResource(R.string.recent_remove_cd, item.name),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(16.dp),
        )
      }
    }
  }
}

@Composable
private fun BandSuggestionPill(
  bandName: String,
  accentColor: Color,
  onClick: () -> Unit,
  tag: String,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier = Modifier
      .heightIn(min = 48.dp)
      .border(
        width = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
        shape = RoundedCornerShape(14.dp),
      )
      .testTag(tag),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.History,
        contentDescription = null,
        tint = accentColor,
        modifier = Modifier.size(16.dp),
      )
      Text(
        text = bandName,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

@Composable
private fun OrbitLoadedContent(
  orbit: ArtistOrbitData,
  alternateMatches: List<Artist>,
  viewMode: ExploreViewMode,
  depthMode: OrbitDepthMode,
  secondOrderData: SecondOrderOrbitData?,
  isLoadingSecondOrder: Boolean,
  secondOrderError: String?,
  relatedFilter: String,
  selectedOrbitNode: Artist?,
  audioState: AudioPlaybackState,
  bottomPadding: androidx.compose.ui.unit.Dp,
  onViewModeChange: (ExploreViewMode) -> Unit,
  onDepthModeChange: (OrbitDepthMode) -> Unit,
  onRelatedFilterChange: (String) -> Unit,
  onSelectOrbitNode: (Artist?) -> Unit,
  onOpenArtistProfile: (Artist) -> Unit,
  onOpenYtmPlaylistBuilder: () -> Unit,
  onExploreArtist: (Artist) -> Unit,
  onSelectAlternate: (Artist) -> Unit,
  onToggleTrack: (Track) -> Unit,
) {
  val filteredRelated = remember(orbit.relatedArtists, relatedFilter) {
    val clean = relatedFilter.trim()
    if (clean.isEmpty()) {
      orbit.relatedArtists
    } else {
      orbit.relatedArtists.filter { it.name.contains(clean, ignoreCase = true) }
    }
  }

  val filteredSecondOrder = remember(secondOrderData, relatedFilter) {
    val list = secondOrderData?.secondOrderArtists.orEmpty()
    val clean = relatedFilter.trim()
    if (clean.isEmpty()) {
      list
    } else {
      list.filter {
        it.artist.name.contains(clean, ignoreCase = true) ||
          it.connectedVia.any { p -> p.name.contains(clean, ignoreCase = true) }
      }
    }
  }

  val rankById = remember(orbit.relatedArtists) {
    orbit.relatedArtists.mapIndexed { idx, artist -> artist.id to (idx + 1) }.toMap()
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val isWideLayout = maxWidth >= 900.dp

    if (isWideLayout) {
      // Adaptive Two-Pane Layout for Tablets & Unfolded Foldables (390dp Spotlight + 1fr Related)
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
      ) {
        Column(
          modifier = Modifier
            .width(390.dp)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(bottom = bottomPadding),
        ) {
          ArtistHeroSpotlight(
            orbit = orbit,
            alternateMatches = alternateMatches,
            audioState = audioState,
            onSelectAlternate = onSelectAlternate,
            onOpenArtistProfile = onOpenArtistProfile,
            onOpenYtmPlaylistBuilder = onOpenYtmPlaylistBuilder,
            onToggleTrack = onToggleTrack,
          )
        }

        Column(
          modifier = Modifier
            .weight(1f)
            .fillMaxHeight(),
        ) {
          RelatedArtistsPane(
            orbit = orbit,
            filteredRelated = filteredRelated,
            filteredSecondOrder = filteredSecondOrder,
            rankById = rankById,
            viewMode = viewMode,
            depthMode = depthMode,
            secondOrderData = secondOrderData,
            isLoadingSecondOrder = isLoadingSecondOrder,
            secondOrderError = secondOrderError,
            relatedFilter = relatedFilter,
            selectedOrbitNode = selectedOrbitNode,
            gridColumns = 3,
            includeSpotlightHeader = false,
            alternateMatches = emptyList(),
            audioState = audioState,
            bottomPadding = bottomPadding,
            onViewModeChange = onViewModeChange,
            onDepthModeChange = onDepthModeChange,
            onRelatedFilterChange = onRelatedFilterChange,
            onSelectOrbitNode = onSelectOrbitNode,
            onOpenArtistProfile = onOpenArtistProfile,
            onOpenYtmPlaylistBuilder = onOpenYtmPlaylistBuilder,
            onExploreArtist = onExploreArtist,
            onSelectAlternate = onSelectAlternate,
            onToggleTrack = onToggleTrack,
          )
        }
      }
    } else {
      // Single-Column Mobile Layout
      RelatedArtistsPane(
        orbit = orbit,
        filteredRelated = filteredRelated,
        filteredSecondOrder = filteredSecondOrder,
        rankById = rankById,
        viewMode = viewMode,
        depthMode = depthMode,
        secondOrderData = secondOrderData,
        isLoadingSecondOrder = isLoadingSecondOrder,
        secondOrderError = secondOrderError,
        relatedFilter = relatedFilter,
        selectedOrbitNode = selectedOrbitNode,
        gridColumns = if (maxWidth >= 560.dp) 3 else 2,
        includeSpotlightHeader = true,
        alternateMatches = alternateMatches,
        audioState = audioState,
        bottomPadding = bottomPadding,
        onViewModeChange = onViewModeChange,
        onDepthModeChange = onDepthModeChange,
        onRelatedFilterChange = onRelatedFilterChange,
        onSelectOrbitNode = onSelectOrbitNode,
        onOpenArtistProfile = onOpenArtistProfile,
        onOpenYtmPlaylistBuilder = onOpenYtmPlaylistBuilder,
        onExploreArtist = onExploreArtist,
        onSelectAlternate = onSelectAlternate,
        onToggleTrack = onToggleTrack,
        modifier = Modifier.padding(horizontal = 16.dp),
      )
    }
  }
}

@Composable
private fun RelatedArtistsPane(
  orbit: ArtistOrbitData,
  filteredRelated: List<Artist>,
  filteredSecondOrder: List<com.example.data.SecondOrderArtist>,
  rankById: Map<Long, Int>,
  viewMode: ExploreViewMode,
  depthMode: OrbitDepthMode,
  secondOrderData: SecondOrderOrbitData?,
  isLoadingSecondOrder: Boolean,
  secondOrderError: String?,
  relatedFilter: String,
  selectedOrbitNode: Artist?,
  gridColumns: Int,
  includeSpotlightHeader: Boolean,
  alternateMatches: List<Artist>,
  audioState: AudioPlaybackState,
  bottomPadding: androidx.compose.ui.unit.Dp,
  onViewModeChange: (ExploreViewMode) -> Unit,
  onDepthModeChange: (OrbitDepthMode) -> Unit,
  onRelatedFilterChange: (String) -> Unit,
  onSelectOrbitNode: (Artist?) -> Unit,
  onOpenArtistProfile: (Artist) -> Unit,
  onOpenYtmPlaylistBuilder: () -> Unit,
  onExploreArtist: (Artist) -> Unit,
  onSelectAlternate: (Artist) -> Unit,
  onToggleTrack: (Track) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val secondOrderCount = secondOrderData
    ?.takeIf { it.centerArtistId == orbit.artist.id }
    ?.secondOrderArtists
    ?.size

  if (viewMode == ExploreViewMode.ORBIT_MAP) {
    LazyColumn(
      modifier = modifier
        .fillMaxSize()
        .navigationBarsPadding(),
      contentPadding = PaddingValues(bottom = bottomPadding),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      if (includeSpotlightHeader) {
        item(key = "spotlight") {
          ArtistHeroSpotlight(
            orbit = orbit,
            alternateMatches = alternateMatches,
            audioState = audioState,
            onSelectAlternate = onSelectAlternate,
            onOpenArtistProfile = onOpenArtistProfile,
            onOpenYtmPlaylistBuilder = onOpenYtmPlaylistBuilder,
            onToggleTrack = onToggleTrack,
          )
        }
      }
      item(key = "related_header") {
        RelatedSectionHeader(
          relatedCount = orbit.relatedArtists.size,
          viewMode = viewMode,
          onViewModeChange = onViewModeChange,
        )
      }
      item(key = "depth_toggle") {
        OrbitDepthToggleBar(
          depthMode = depthMode,
          isLoadingSecondOrder = isLoadingSecondOrder,
          secondOrderCount = secondOrderCount,
          onDepthModeChange = onDepthModeChange,
        )
      }
      if (secondOrderError != null && depthMode == OrbitDepthMode.EXTENDED_SECOND_ORDER) {
        item(key = "second_order_error") {
          Text(
            text = secondOrderError,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        }
      }
      item(key = "orbit_canvas") {
        if (orbit.relatedArtists.isEmpty()) {
          EmptyRelatedCard(artistName = orbit.artist.name)
        } else {
          SonicOrbitMap(
            centerArtist = orbit.artist,
            relatedArtists = orbit.relatedArtists,
            depthMode = depthMode,
            secondOrderData = secondOrderData,
            isLoadingSecondOrder = isLoadingSecondOrder,
            selectedNode = selectedOrbitNode,
            onSelectNode = onSelectOrbitNode,
            onOpenProfile = onOpenArtistProfile,
            onExploreArtist = onExploreArtist,
          )
        }
      }
      orbit.research?.let { research ->
        item(key = "research_summary_orbit") {
          OrbitResearchSummaryCard(
            research = research,
            onOpenSourceUrl = { uri -> openExternalUrl(context, uri) },
          )
        }
      }
    }
  } else {
    LazyVerticalGrid(
      columns = GridCells.Fixed(gridColumns),
      modifier = modifier
        .fillMaxSize()
        .navigationBarsPadding()
        .testTag("related_artists_grid"),
      contentPadding = PaddingValues(bottom = bottomPadding),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (includeSpotlightHeader) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "spotlight") {
          ArtistHeroSpotlight(
            orbit = orbit,
            alternateMatches = alternateMatches,
            audioState = audioState,
            onSelectAlternate = onSelectAlternate,
            onOpenArtistProfile = onOpenArtistProfile,
            onOpenYtmPlaylistBuilder = onOpenYtmPlaylistBuilder,
            onToggleTrack = onToggleTrack,
          )
        }
      }

      item(span = { GridItemSpan(maxLineSpan) }, key = "related_header") {
        RelatedSectionHeader(
          relatedCount = orbit.relatedArtists.size,
          viewMode = viewMode,
          onViewModeChange = onViewModeChange,
          modifier = Modifier.padding(top = 4.dp),
        )
      }

      item(span = { GridItemSpan(maxLineSpan) }, key = "depth_toggle") {
        OrbitDepthToggleBar(
          depthMode = depthMode,
          isLoadingSecondOrder = isLoadingSecondOrder,
          secondOrderCount = secondOrderCount,
          onDepthModeChange = onDepthModeChange,
        )
      }

      orbit.research?.let { research ->
        item(span = { GridItemSpan(maxLineSpan) }, key = "research_summary_cards") {
          OrbitResearchSummaryCard(
            research = research,
            onOpenSourceUrl = { uri -> openExternalUrl(context, uri) },
          )
        }
      }

      if (orbit.relatedArtists.size > 6) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "related_filter") {
          RelatedFilterBar(
            filterText = relatedFilter,
            onFilterChange = onRelatedFilterChange,
          )
        }
      }

      if (orbit.relatedArtists.isEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "empty_related") {
          EmptyRelatedCard(artistName = orbit.artist.name)
        }
      } else if (filteredRelated.isEmpty() && filteredSecondOrder.isEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "empty_filter") {
          Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "No related artists match \"$relatedFilter\"",
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
              modifier = Modifier.padding(24.dp),
            )
          }
        }
      } else {
        itemsIndexed(
          items = filteredRelated,
          key = { _, artist -> "first_${artist.id}" },
        ) { _, artist ->
          RelatedArtistCard(
            artist = artist,
            rank = rankById[artist.id] ?: 1,
            onOpenProfile = { onOpenArtistProfile(artist) },
            onExploreOrbit = { onExploreArtist(artist) },
          )
        }
      }

      // Extended (2nd-Order) Discoveries section in Cards view
      if (depthMode == OrbitDepthMode.EXTENDED_SECOND_ORDER && orbit.relatedArtists.isNotEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "second_order_header") {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = 12.dp, bottom = 2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            Text(
              text = stringResource(R.string.second_order_section_title),
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.tertiary,
            )
            if (isLoadingSecondOrder) {
              Text(
                text = stringResource(R.string.second_order_loading),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            } else if (secondOrderError != null) {
              Text(
                text = secondOrderError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
              )
            } else {
              Text(
                text = stringResource(R.string.second_order_count_format, filteredSecondOrder.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        if (!isLoadingSecondOrder && filteredSecondOrder.isNotEmpty()) {
          itemsIndexed(
            items = filteredSecondOrder,
            key = { _, item -> "second_${item.artist.id}" },
          ) { idx, item ->
            val viaLabel = item.connectedVia.take(2).joinToString(", ") { it.name }
            RelatedArtistCard(
              artist = item.artist,
              rank = idx + 1,
              viaLabel = viaLabel.ifBlank { null },
              onOpenProfile = { onOpenArtistProfile(item.artist) },
              onExploreOrbit = { onExploreArtist(item.artist) },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun EmptyRelatedCard(artistName: String) {
  Surface(
    shape = RoundedCornerShape(22.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp)),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(28.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.Album,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.size(36.dp),
      )
      Text(
        text = stringResource(R.string.empty_related_title),
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
      )
      Text(
        text = stringResource(R.string.empty_related_subtitle, artistName),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
    }
  }
}

@Composable
private fun LoadingOrbitView(
  targetName: String,
  isSearch: Boolean,
) {
  val infiniteTransition = rememberInfiniteTransition(label = "loading_spin")
  val rotation by infiniteTransition.animateFloat(
    initialValue = 0f,
    targetValue = 360f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 1800, easing = LinearEasing)
    ),
    label = "loading_rotation",
  )

  Box(
    modifier = Modifier
      .fillMaxSize()
      .padding(24.dp)
      .testTag("loading_view"),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Box(
        modifier = Modifier
          .size(72.dp)
          .rotate(rotation)
          .clip(CircleShape)
          .background(
            Brush.sweepGradient(
              listOf(
                MaterialTheme.colorScheme.primary,
                MaterialTheme.colorScheme.secondary,
                MaterialTheme.colorScheme.surfaceContainerHigh,
              )
            )
          )
          .padding(5.dp)
          .clip(CircleShape)
          .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Rounded.Album,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(32.dp),
        )
      }
      Text(
        text = if (isSearch) {
          stringResource(R.string.loading_searching, targetName)
        } else {
          stringResource(R.string.loading_related, targetName)
        },
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptySearchView(
  query: String,
  recentExplorations: List<RecentExploration>,
  onRecentSelected: (RecentExploration) -> Unit,
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .padding(24.dp)
      .testTag("empty_search_view"),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
      modifier = Modifier.widthIn(max = 460.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.SearchOff,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.size(44.dp),
      )
      Text(
        text = stringResource(R.string.empty_search_title, query),
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
      )
      Text(
        text = stringResource(R.string.empty_search_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
      if (recentExplorations.isNotEmpty()) {
        Spacer(modifier = Modifier.height(6.dp))
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          recentExplorations.forEach { item ->
            BandSuggestionPill(
              bandName = item.name,
              accentColor = MaterialTheme.colorScheme.tertiary,
              onClick = { onRecentSelected(item) },
              tag = "empty_recent_band_${item.name.lowercase().replace(' ', '_')}",
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ErrorStateView(
  message: String,
  onRetry: () -> Unit,
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .padding(24.dp)
      .testTag("error_view"),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.surfaceContainer,
      modifier = Modifier
        .widthIn(max = 420.dp)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp)),
    ) {
      Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.ErrorOutline,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.error,
          modifier = Modifier.size(40.dp),
        )
        Text(
          text = stringResource(R.string.error_network_title),
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = message,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
        Button(
          onClick = onRetry,
          shape = RoundedCornerShape(14.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("error_retry_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.size(8.dp))
          Text(
            text = stringResource(R.string.error_retry),
            style = MaterialTheme.typography.labelLarge,
          )
        }
      }
    }
  }
}
