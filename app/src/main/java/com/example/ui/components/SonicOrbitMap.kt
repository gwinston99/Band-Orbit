package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.Artist
import com.example.data.SecondOrderArtist
import com.example.data.SecondOrderOrbitData
import com.example.data.formatFanCount
import com.example.ui.OrbitDepthMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private data class OrbitNodePlacement(
  val artist: Artist,
  val order: Int, // 1 = direct related, 2 = 2nd-order related
  val isInnerRing: Boolean,
  val angleRad: Double,
  val connectedVia: List<Artist> = emptyList(),
)

@Composable
fun SonicOrbitMap(
  centerArtist: Artist,
  relatedArtists: List<Artist>,
  depthMode: OrbitDepthMode,
  secondOrderData: SecondOrderOrbitData?,
  isLoadingSecondOrder: Boolean,
  selectedNode: Artist?,
  onSelectNode: (Artist?) -> Unit,
  onOpenProfile: (Artist) -> Unit,
  onExploreArtist: (Artist) -> Unit,
  modifier: Modifier = Modifier,
) {
  val isExtendedActive = depthMode == OrbitDepthMode.EXTENDED_SECOND_ORDER &&
    secondOrderData != null &&
    secondOrderData.centerArtistId == centerArtist.id &&
    secondOrderData.secondOrderArtists.isNotEmpty()

  // Compute non-overlapping orbital node positions for Simple (1st-order) vs Extended (2nd-order)
  val nodePlacements = remember(centerArtist.id, relatedArtists, depthMode, secondOrderData) {
    if (isExtendedActive && secondOrderData != null) {
      buildExtendedPlacements(secondOrderData)
    } else {
      buildSimplePlacements(relatedArtists)
    }
  }

  val placementById = remember(nodePlacements) {
    nodePlacements.associateBy { it.artist.id }
  }

  val selectedPlacement = selectedNode?.let { placementById[it.id] }

  val infiniteTransition = rememberInfiniteTransition(label = "orbit_pulse")
  val pulseAlpha by infiniteTransition.animateFloat(
    initialValue = 0.20f,
    targetValue = 0.55f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 2600, easing = LinearEasing),
      repeatMode = RepeatMode.Reverse,
    ),
    label = "pulse_alpha",
  )

  val primaryColor = MaterialTheme.colorScheme.primary
  val secondaryColor = MaterialTheme.colorScheme.secondary
  val tertiaryColor = MaterialTheme.colorScheme.tertiary
  val outlineColor = MaterialTheme.colorScheme.outline

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.surfaceContainerLowest,
      modifier = Modifier
        .fillMaxWidth()
        .border(
          width = 1.dp,
          color = if (depthMode == OrbitDepthMode.EXTENDED_SECOND_ORDER) {
            tertiaryColor.copy(alpha = 0.45f)
          } else {
            MaterialTheme.colorScheme.outlineVariant
          },
          shape = RoundedCornerShape(24.dp),
        )
        .testTag("sonic_orbit_map"),
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        // Color-coded legend bar
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            LegendDot(color = primaryColor, label = stringResource(R.string.legend_center))
            LegendDot(color = secondaryColor, label = stringResource(R.string.legend_first_order))
            if (depthMode == OrbitDepthMode.EXTENDED_SECOND_ORDER) {
              LegendDot(color = tertiaryColor, label = stringResource(R.string.legend_second_order))
            }
          }

          if (depthMode == OrbitDepthMode.EXTENDED_SECOND_ORDER && isLoadingSecondOrder) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              modifier = Modifier.testTag("orbit_second_order_spinner"),
            ) {
              CircularProgressIndicator(
                modifier = Modifier.size(13.dp),
                strokeWidth = 2.dp,
                color = tertiaryColor,
              )
              Text(
                text = "2nd order…",
                style = MaterialTheme.typography.labelSmall,
                color = tertiaryColor,
              )
            }
          }
        }

        BoxWithConstraints(
          modifier = Modifier
            .align(Alignment.CenterHorizontally)
            .fillMaxWidth()
            .widthIn(max = if (depthMode == OrbitDepthMode.EXTENDED_SECOND_ORDER) 500.dp else 440.dp)
            .aspectRatio(1f)
            .clickable { onSelectNode(null) },
        ) {
          val density = LocalDensity.current
          val widthPx = with(density) { maxWidth.toPx() }
          val heightPx = with(density) { maxHeight.toPx() }
          val centerX = widthPx / 2f
          val centerY = heightPx / 2f
          val minDim = min(widthPx, heightPx)
          val innerRadiusPx = minDim * if (isExtendedActive) 0.235f else 0.255f
          val outerRadiusPx = minDim * if (isExtendedActive) 0.435f else 0.42f

          // Atmospheric cosmic vinyl canvas & real graph edges
          Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val canvasMin = min(size.width, size.height)
            val rInner = canvasMin * if (isExtendedActive) 0.235f else 0.255f
            val rOuter = canvasMin * if (isExtendedActive) 0.435f else 0.42f

            // Ambient radial glow behind center artist
            drawCircle(
              brush = Brush.radialGradient(
                colors = listOf(
                  primaryColor.copy(alpha = pulseAlpha * 0.42f),
                  (if (isExtendedActive) tertiaryColor else secondaryColor)
                    .copy(alpha = pulseAlpha * 0.14f),
                  Color.Transparent,
                ),
                center = c,
                radius = rOuter * 1.15f,
              ),
              radius = rOuter * 1.15f,
              center = c,
            )

            // Concentric orbital groove rings
            drawCircle(
              color = secondaryColor.copy(alpha = 0.30f),
              radius = rInner,
              center = c,
              style = Stroke(
                width = 2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)),
              ),
            )
            drawCircle(
              color = if (isExtendedActive) {
                tertiaryColor.copy(alpha = 0.34f)
              } else {
                outlineColor.copy(alpha = 0.45f)
              },
              radius = rOuter,
              center = c,
              style = Stroke(
                width = if (isExtendedActive) 2f else 1.5f,
                pathEffect = if (isExtendedActive) {
                  PathEffect.dashPathEffect(floatArrayOf(6f, 8f))
                } else {
                  null
                },
              ),
            )

            // Precompute exact coordinates for every node so 2nd-order edges connect parent -> child
            val coordById = HashMap<Long, Offset>(nodePlacements.size)
            nodePlacements.forEach { node ->
              val r = if (node.isInnerRing) rInner else rOuter
              coordById[node.artist.id] = Offset(
                x = c.x + (r * cos(node.angleRad)).toFloat(),
                y = c.y + (r * sin(node.angleRad)).toFloat(),
              )
            }

            val selectedId = selectedNode?.id
            val selectedParentIds = selectedPlacement?.connectedVia?.map { it.id }?.toSet().orEmpty()

            // Draw graph edges
            nodePlacements.forEach { node ->
              val nodePos = coordById[node.artist.id] ?: return@forEach
              if (node.order == 1) {
                // Edge from Center -> 1st-order artist
                val isHighlighted = selectedId == node.artist.id || node.artist.id in selectedParentIds
                val isDimmed = selectedId != null && !isHighlighted
                drawLine(
                  color = when {
                    isHighlighted -> primaryColor.copy(alpha = 0.92f)
                    isDimmed -> secondaryColor.copy(alpha = 0.12f)
                    node.isInnerRing -> secondaryColor.copy(alpha = 0.38f)
                    else -> outlineColor.copy(alpha = 0.26f)
                  },
                  start = c,
                  end = nodePos,
                  strokeWidth = if (isHighlighted) 3.5f else 1.6f,
                )
              } else {
                // 2nd-order edges from each connected 1st-order parent -> 2nd-order artist
                node.connectedVia.forEach { parent ->
                  val parentPos = coordById[parent.id] ?: return@forEach
                  val isHighlighted = selectedId == node.artist.id || selectedId == parent.id
                  val isDimmed = selectedId != null && !isHighlighted
                  drawLine(
                    color = when {
                      isHighlighted -> tertiaryColor.copy(alpha = 0.95f)
                      isDimmed -> tertiaryColor.copy(alpha = 0.08f)
                      else -> tertiaryColor.copy(alpha = 0.32f)
                    },
                    start = parentPos,
                    end = nodePos,
                    strokeWidth = if (isHighlighted) 3.0f else 1.4f,
                  )
                }
              }
            }
          }

          // Center Vinyl Hub (Searched Band)
          val centerSizeDp = if (isExtendedActive) 66.dp else 76.dp
          val centerSizePx = with(density) { centerSizeDp.toPx() }
          Box(
            modifier = Modifier
              .offset {
                IntOffset(
                  x = (centerX - centerSizePx / 2f).roundToInt(),
                  y = (centerY - centerSizePx / 2f).roundToInt(),
                )
              }
              .size(centerSizeDp)
              .clip(CircleShape)
              .border(3.dp, primaryColor, CircleShape)
              .padding(3.dp)
              .clip(CircleShape)
              .background(MaterialTheme.colorScheme.surfaceContainerHigh)
              .clickable { onOpenProfile(centerArtist) }
              .testTag("orbit_center_artist"),
            contentAlignment = Alignment.Center,
          ) {
            if (centerArtist.imageUrl != null) {
              AsyncImage(
                model = centerArtist.imageUrl,
                contentDescription = stringResource(R.string.artist_photo_cd, centerArtist.name),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
              )
            } else {
              Icon(
                imageVector = Icons.Rounded.Album,
                contentDescription = null,
                tint = primaryColor,
                modifier = Modifier.size(30.dp),
              )
            }
          }

          // Orbiting Artist Nodes (1st-order & 2nd-order)
          nodePlacements.forEach { node ->
            val r = if (node.isInnerRing) innerRadiusPx else outerRadiusPx
            val nodeX = centerX + (r * cos(node.angleRad)).toFloat()
            val nodeY = centerY + (r * sin(node.angleRad)).toFloat()
            val isSelected = selectedNode?.id == node.artist.id
            val isConnectedParent = selectedPlacement?.connectedVia?.any { it.id == node.artist.id } == true
            val isConnectedChild = selectedPlacement?.order == 1 &&
              node.connectedVia.any { it.id == selectedPlacement.artist.id }

            val avatarSizeDp = when {
              isSelected -> 50.dp
              isExtendedActive && node.order == 1 -> 44.dp
              isExtendedActive && node.order == 2 -> 36.dp
              node.isInnerRing -> 48.dp
              else -> 42.dp
            }
            val blockWidthDp = if (isExtendedActive && node.order == 2) 72.dp else 78.dp
            val blockWidthPx = with(density) { blockWidthDp.toPx() }
            val avatarSizePx = with(density) { avatarSizeDp.toPx() }

            val ringColor = when {
              isSelected -> primaryColor
              isConnectedParent -> primaryColor.copy(alpha = 0.85f)
              isConnectedChild -> tertiaryColor
              node.order == 2 -> tertiaryColor.copy(alpha = 0.85f)
              node.isInnerRing -> secondaryColor
              else -> outlineColor
            }

            Column(
              modifier = Modifier
                .offset {
                  IntOffset(
                    x = (nodeX - blockWidthPx / 2f).roundToInt(),
                    y = (nodeY - avatarSizePx / 2f).roundToInt(),
                  )
                }
                .width(blockWidthDp)
                .clip(RoundedCornerShape(12.dp))
                .clickable {
                  if (isSelected) {
                    onExploreArtist(node.artist)
                  } else {
                    onSelectNode(node.artist)
                  }
                }
                .testTag(
                  if (node.order == 2) "orbit_second_node_${node.artist.id}"
                  else "orbit_node_${node.artist.id}"
                ),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Box(
                modifier = Modifier
                  .size(avatarSizeDp)
                  .clip(CircleShape)
                  .border(
                    width = if (isSelected || isConnectedParent || isConnectedChild) 2.5.dp else 1.5.dp,
                    color = ringColor,
                    shape = CircleShape,
                  )
                  .padding(2.dp)
                  .clip(CircleShape)
                  .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center,
              ) {
                if (node.artist.imageUrl != null) {
                  AsyncImage(
                    model = node.artist.imageUrl,
                    contentDescription = stringResource(R.string.preview_artist_cd, node.artist.name),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                  )
                } else {
                  Icon(
                    imageVector = Icons.Rounded.Album,
                    contentDescription = stringResource(R.string.preview_artist_cd, node.artist.name),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }

              Spacer(modifier = Modifier.height(2.dp))

              Text(
                text = node.artist.name,
                style = MaterialTheme.typography.labelSmall,
                color = when {
                  isSelected -> primaryColor
                  node.order == 2 -> tertiaryColor
                  else -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                  .clip(RoundedCornerShape(6.dp))
                  .background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.88f))
                  .padding(horizontal = 4.dp, vertical = 1.dp),
              )
            }
          }
        }

        // Subtle helper caption at bottom of canvas
        Text(
          text = stringResource(R.string.orbit_hint),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        )
      }
    }

    // Selected Orbit Node Inspector Card
    AnimatedVisibility(
      visible = selectedNode != null,
      enter = fadeIn(),
      exit = fadeOut(),
    ) {
      selectedNode?.let { artist ->
        val viaNames = selectedPlacement?.connectedVia
          ?.take(2)
          ?.joinToString(", ") { it.name }
          .orEmpty()
        val isSecondOrder = selectedPlacement?.order == 2

        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          modifier = Modifier
            .fillMaxWidth()
            .border(
              width = 1.dp,
              color = (if (isSecondOrder) tertiaryColor else primaryColor).copy(alpha = 0.65f),
              shape = RoundedCornerShape(20.dp),
            )
            .testTag("orbit_inspector_card"),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              AsyncImage(
                model = artist.imageUrl,
                contentDescription = stringResource(R.string.artist_photo_cd, artist.name),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                  .size(52.dp)
                  .clip(CircleShape)
                  .background(MaterialTheme.colorScheme.surfaceContainer),
              )
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                Text(
                  text = if (isSecondOrder && viaNames.isNotBlank()) {
                    stringResource(R.string.badge_second_order_via, viaNames).uppercase()
                  } else if (!artist.category.isNullOrBlank()) {
                    "1ST ORDER · ${artist.category.uppercase()}"
                  } else {
                    stringResource(R.string.badge_first_order)
                  },
                  style = MaterialTheme.typography.labelSmall,
                  color = if (isSecondOrder) tertiaryColor else secondaryColor,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = artist.name,
                  style = MaterialTheme.typography.titleMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = if (artist.fanCount > 0) {
                    stringResource(R.string.fans_label_format, formatFanCount(artist.fanCount))
                  } else {
                    artist.source ?: stringResource(R.string.external_artist_source_fallback)
                  },
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              OutlinedButton(
                onClick = { onOpenProfile(artist) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 48.dp)
                  .testTag("orbit_profile_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Info,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = stringResource(R.string.profile_view_button),
                  style = MaterialTheme.typography.labelLarge,
                )
              }
              Button(
                onClick = { onExploreArtist(artist) },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                  containerColor = MaterialTheme.colorScheme.primary,
                  contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 48.dp)
                  .testTag("orbit_jump_button"),
              ) {
                Text(
                  text = stringResource(R.string.explore_orbit_action),
                  style = MaterialTheme.typography.labelLarge,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun LegendDot(
  color: Color,
  label: String,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    Box(
      modifier = Modifier
        .size(8.dp)
        .clip(CircleShape)
        .background(color),
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

private fun buildSimplePlacements(relatedArtists: List<Artist>): List<OrbitNodePlacement> {
  val mapped = relatedArtists.take(12)
  val innerCount = min(5, mapped.size)
  val outerArtists = mapped.drop(innerCount)

  return buildList {
    for (i in 0 until innerCount) {
      val angle = -PI / 2.0 + (2.0 * PI * i / innerCount.coerceAtLeast(1))
      add(
        OrbitNodePlacement(
          artist = mapped[i],
          order = 1,
          isInnerRing = true,
          angleRad = angle,
        )
      )
    }
    outerArtists.forEachIndexed { idx, artist ->
      val angle = -PI / 2.0 + (PI / outerArtists.size.coerceAtLeast(1)) +
        (2.0 * PI * idx / outerArtists.size.coerceAtLeast(1))
      add(
        OrbitNodePlacement(
          artist = artist,
          order = 1,
          isInnerRing = false,
          angleRad = angle,
        )
      )
    }
  }
}

private fun buildExtendedPlacements(data: SecondOrderOrbitData): List<OrbitNodePlacement> {
  val parents = data.innerParents.take(6)
  if (parents.isEmpty()) return emptyList()

  val parentAngles = HashMap<Long, Double>()
  val placements = mutableListOf<OrbitNodePlacement>()
  val sectorStep = (2.0 * PI) / parents.size

  parents.forEachIndexed { idx, parent ->
    val angle = -PI / 2.0 + sectorStep * idx
    parentAngles[parent.id] = angle
    placements.add(
      OrbitNodePlacement(
        artist = parent,
        order = 1,
        isInnerRing = true,
        angleRad = angle,
      )
    )
  }

  // Assign up to 2 unique 2nd-order artists into each parent's angular sector to avoid overlap
  val usedChildIds = HashSet<Long>()
  val childrenByParent = HashMap<Long, MutableList<SecondOrderArtist>>()
  parents.forEach { childrenByParent[it.id] = mutableListOf() }

  // First pass: assign each 2nd-order artist to its first available parent with capacity < 2
  data.secondOrderArtists.forEach { second ->
    if (usedChildIds.size >= 12) return@forEach
    val targetParent = second.connectedVia.firstOrNull { parent ->
      val bucket = childrenByParent[parent.id]
      bucket != null && bucket.size < 2
    }
    if (targetParent != null && usedChildIds.add(second.artist.id)) {
      childrenByParent[targetParent.id]?.add(second)
    }
  }

  parents.forEach { parent ->
    val parentAngle = parentAngles[parent.id] ?: return@forEach
    val children = childrenByParent[parent.id].orEmpty()
    when (children.size) {
      1 -> {
        placements.add(
          OrbitNodePlacement(
            artist = children[0].artist,
            order = 2,
            isInnerRing = false,
            angleRad = parentAngle,
            connectedVia = children[0].connectedVia,
          )
        )
      }
      2 -> {
        val delta = sectorStep * 0.24
        placements.add(
          OrbitNodePlacement(
            artist = children[0].artist,
            order = 2,
            isInnerRing = false,
            angleRad = parentAngle - delta,
            connectedVia = children[0].connectedVia,
          )
        )
        placements.add(
          OrbitNodePlacement(
            artist = children[1].artist,
            order = 2,
            isInnerRing = false,
            angleRad = parentAngle + delta,
            connectedVia = children[1].connectedVia,
          )
        )
      }
    }
  }

  return placements
}
