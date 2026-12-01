package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import com.example.data.Artist
import com.example.data.formatFanCount
import com.example.ui.ExploreViewMode
import com.example.ui.OrbitDepthMode

@Composable
fun RelatedSectionHeader(
  relatedCount: Int,
  viewMode: ExploreViewMode,
  onViewModeChange: (ExploreViewMode) -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column {
      Text(
        text = stringResource(R.string.related_artists_title),
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
      )
      Text(
        text = stringResource(R.string.related_count_format, relatedCount),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.secondary,
      )
    }

    // Segmented Cards / Orbit Map Toggle
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = MaterialTheme.colorScheme.surfaceContainer,
      modifier = Modifier
        .border(
          width = 1.dp,
          color = MaterialTheme.colorScheme.outlineVariant,
          shape = RoundedCornerShape(14.dp),
        ),
    ) {
      Row(
        modifier = Modifier.padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        ViewModeChip(
          selected = viewMode == ExploreViewMode.CARDS,
          label = stringResource(R.string.view_mode_grid),
          icon = Icons.Rounded.GridView,
          onClick = { onViewModeChange(ExploreViewMode.CARDS) },
          tag = "view_mode_cards_button",
        )
        ViewModeChip(
          selected = viewMode == ExploreViewMode.ORBIT_MAP,
          label = stringResource(R.string.view_mode_orbit),
          icon = Icons.Rounded.Hub,
          onClick = { onViewModeChange(ExploreViewMode.ORBIT_MAP) },
          tag = "view_mode_orbit_button",
        )
      }
    }
  }
}

@Composable
private fun ViewModeChip(
  selected: Boolean,
  label: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  onClick: () -> Unit,
  tag: String,
) {
  val bg = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
  val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant

  Row(
    modifier = Modifier
      .clip(RoundedCornerShape(10.dp))
      .background(bg)
      .clickable(onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 10.dp)
      .testTag(tag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = fg,
      modifier = Modifier.size(16.dp),
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelLarge,
      color = fg,
    )
  }
}

@Composable
fun OrbitDepthToggleBar(
  depthMode: OrbitDepthMode,
  isLoadingSecondOrder: Boolean,
  secondOrderCount: Int?,
  onDepthModeChange: (OrbitDepthMode) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
    modifier = modifier
      .fillMaxWidth()
      .border(
        width = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
        shape = RoundedCornerShape(16.dp),
      )
      .testTag("orbit_depth_toggle_bar"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(5.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      DepthToggleOption(
        selected = depthMode == OrbitDepthMode.SIMPLE_FIRST_ORDER,
        title = stringResource(R.string.depth_simple_label),
        subtitle = stringResource(R.string.depth_simple_desc),
        accentColor = MaterialTheme.colorScheme.secondary,
        isLoading = false,
        onClick = { onDepthModeChange(OrbitDepthMode.SIMPLE_FIRST_ORDER) },
        tag = "depth_simple_button",
        modifier = Modifier.weight(1f),
      )
      DepthToggleOption(
        selected = depthMode == OrbitDepthMode.EXTENDED_SECOND_ORDER,
        title = stringResource(R.string.depth_extended_label),
        subtitle = if (depthMode == OrbitDepthMode.EXTENDED_SECOND_ORDER && secondOrderCount != null && !isLoadingSecondOrder) {
          stringResource(R.string.second_order_count_format, secondOrderCount)
        } else {
          stringResource(R.string.depth_extended_desc)
        },
        accentColor = MaterialTheme.colorScheme.tertiary,
        isLoading = depthMode == OrbitDepthMode.EXTENDED_SECOND_ORDER && isLoadingSecondOrder,
        onClick = { onDepthModeChange(OrbitDepthMode.EXTENDED_SECOND_ORDER) },
        tag = "depth_extended_button",
        modifier = Modifier.weight(1f),
      )
    }
  }
}

@Composable
private fun DepthToggleOption(
  selected: Boolean,
  title: String,
  subtitle: String,
  accentColor: Color,
  isLoading: Boolean,
  onClick: () -> Unit,
  tag: String,
  modifier: Modifier = Modifier,
) {
  val bg = if (selected) {
    accentColor.copy(alpha = 0.18f)
  } else {
    Color.Transparent
  }
  val borderColor = if (selected) {
    accentColor.copy(alpha = 0.75f)
  } else {
    Color.Transparent
  }

  Row(
    modifier = modifier
      .clip(RoundedCornerShape(12.dp))
      .background(bg)
      .border(1.dp, borderColor, RoundedCornerShape(12.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 10.dp)
      .testTag(tag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    if (isLoading) {
      CircularProgressIndicator(
        modifier = Modifier.size(16.dp),
        strokeWidth = 2.dp,
        color = accentColor,
      )
    } else {
      Icon(
        imageVector = if (selected) Icons.Rounded.RadioButtonChecked else Icons.Rounded.Hub,
        contentDescription = null,
        tint = if (selected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(16.dp),
      )
    }
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.labelSmall,
        color = if (selected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
fun RelatedFilterBar(
  filterText: String,
  onFilterChange: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  OutlinedTextField(
    value = filterText,
    onValueChange = onFilterChange,
    modifier = modifier
      .fillMaxWidth()
      .testTag("related_filter_input"),
    placeholder = {
      Text(
        text = stringResource(R.string.filter_related_placeholder),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    },
    leadingIcon = {
      Icon(
        imageVector = Icons.Rounded.FilterList,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(18.dp),
      )
    },
    trailingIcon = {
      if (filterText.isNotEmpty()) {
        IconButton(onClick = { onFilterChange("") }) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.search_clear_cd),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    },
    singleLine = true,
    shape = RoundedCornerShape(14.dp),
    colors = OutlinedTextFieldDefaults.colors(
      focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
      unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
      focusedBorderColor = MaterialTheme.colorScheme.secondary,
      unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
    ),
  )
}

@Composable
fun RelatedArtistCard(
  artist: Artist,
  rank: Int,
  onOpenProfile: () -> Unit,
  onExploreOrbit: () -> Unit,
  modifier: Modifier = Modifier,
  viaLabel: String? = null,
) {
  val isSecondOrder = viaLabel != null
  Surface(
    onClick = onOpenProfile,
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
    modifier = modifier
      .fillMaxWidth()
      .border(
        width = 1.dp,
        color = if (isSecondOrder) {
          MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)
        } else {
          MaterialTheme.colorScheme.outlineVariant
        },
        shape = RoundedCornerShape(20.dp),
      )
      .testTag(if (isSecondOrder) "second_order_card_${artist.id}" else "related_artist_card_${artist.id}"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      // Portrait with match rank badge & bottom editorial scrim
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(1.12f)
          .background(MaterialTheme.colorScheme.surfaceContainerHigh),
      ) {
        if (artist.imageUrl != null) {
          AsyncImage(
            model = artist.imageUrl,
            contentDescription = stringResource(R.string.artist_photo_cd, artist.name),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.Album,
              contentDescription = stringResource(R.string.artist_photo_cd, artist.name),
              tint = MaterialTheme.colorScheme.outline,
              modifier = Modifier.size(48.dp),
            )
          }
        }

        // Subtle dark gradient at bottom for high contrast
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(
              Brush.verticalGradient(
                colorStops = arrayOf(
                  0.0f to Color.Transparent,
                  0.55f to Color.Transparent,
                  1.0f to Color.Black.copy(alpha = 0.72f),
                )
              )
            )
        )

        // Match Rank or 2nd-Order Degree Pill
        Box(
          modifier = Modifier
            .align(Alignment.TopStart)
            .padding(10.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(
              when {
                isSecondOrder -> MaterialTheme.colorScheme.tertiary
                rank <= 3 -> MaterialTheme.colorScheme.primary
                else -> Color.Black.copy(alpha = 0.65f)
              }
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
          Text(
            text = if (isSecondOrder) "2ND" else stringResource(R.string.match_rank_format, rank),
            style = MaterialTheme.typography.labelSmall,
            color = when {
              isSecondOrder -> MaterialTheme.colorScheme.onTertiary
              rank <= 3 -> MaterialTheme.colorScheme.onPrimary
              else -> Color.White
            },
          )
        }

        // Quick pivot arrow button (48dp touch target) to explore this artist's related artists
        IconButton(
          onClick = onExploreOrbit,
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(4.dp)
            .size(48.dp)
            .testTag("related_artist_pivot_${artist.id}"),
        ) {
          Box(
            modifier = Modifier
              .size(34.dp)
              .clip(CircleShape)
              .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))
              .border(
                width = 1.dp,
                color = if (isSecondOrder) {
                  MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)
                } else {
                  MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                },
                shape = CircleShape,
              ),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
              contentDescription = stringResource(R.string.explore_orbit_action),
              tint = if (isSecondOrder) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(16.dp),
            )
          }
        }
      }

      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          text = artist.name,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (viaLabel != null) {
          Text(
            text = stringResource(R.string.second_order_via_format, viaLabel),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.tertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        } else if (!artist.category.isNullOrBlank()) {
          Text(
            text = artist.category,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Text(
          text = if (artist.fanCount > 0) {
            stringResource(R.string.fans_label_format, formatFanCount(artist.fanCount))
          } else {
            artist.source ?: stringResource(R.string.external_artist_source_fallback)
          },
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OrbitResearchSummaryCard(
  research: com.example.data.OrbitResearchSummary,
  onOpenSourceUrl: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
    modifier = modifier
      .fillMaxWidth()
      .border(
        width = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
        shape = RoundedCornerShape(18.dp),
      )
      .testTag("orbit_research_summary_card"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.research_source_kicker),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.secondary,
        )
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
          Text(
            text = research.primarySource,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      if (research.allMusicCategories.isNotEmpty()) {
        androidx.compose.foundation.layout.FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          research.allMusicCategories.forEach { group ->
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
              Text(
                text = "${group.heading} (${group.artists.size})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
          }
        }
      }

      if (research.lastFmTags.isNotEmpty()) {
        androidx.compose.foundation.layout.FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          research.lastFmTags.take(6).forEach { tag ->
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            ) {
              Text(
                text = tag,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              )
            }
          }
        }
      }

      if (research.sideProjectNotes.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
          research.sideProjectNotes.take(3).forEach { note ->
            Text(
              text = "• $note",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      if (!research.transparencyNote.isNullOrBlank()) {
        Text(
          text = research.transparencyNote,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
        )
      }

      if (research.sources.isNotEmpty()) {
        androidx.compose.foundation.layout.FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          research.sources.take(6).forEach { src ->
            Surface(
              onClick = { onOpenSourceUrl(src.uri) },
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.surfaceContainerHigh,
              modifier = Modifier.border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(10.dp),
              ),
            ) {
              Text(
                text = "${src.domainLabel} ↗",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              )
            }
          }
        }
      }
    }
  }
}
