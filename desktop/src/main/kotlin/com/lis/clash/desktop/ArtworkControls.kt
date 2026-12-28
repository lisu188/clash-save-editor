package com.lis.clash.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.lis.clash.editor.EntitySnapshot
import com.lis.clash.editor.RecordKind
import kotlin.math.roundToInt

@Composable
internal fun ArtworkButton(state: EditorState, actions: EditorActions) {
  var open by remember(state.busy) { mutableStateOf(false) }
  val art = state.artwork
  Box {
    if (state.loadingArtwork)
      CircularProgressIndicator(Modifier.padding(10.dp).size(18.dp), strokeWidth = 2.dp)
    else
      StudioIconButton("Game artwork", Icons.Outlined.Collections, enabled = !state.busy) {
        open = true
      }
    DropdownMenu(open, { open = false }, Modifier.width(288.dp)) {
      Text(
        tr("GAME ARTWORK"),
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (art != null) {
        Text(
          art.installer.toString(),
          Modifier.padding(horizontal = 16.dp),
          style = MaterialTheme.typography.bodySmall,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        DropdownMenuItem(
          text = { Text(tr("Remember this installer")) },
          trailingIcon = { Checkbox(state.rememberInstaller, null) },
          onClick = {
            actions.toggleRememberInstaller()
            open = false
          },
        )
        DropdownMenuItem(
          text = { Text(tr("Use Clash artwork")) },
          trailingIcon = { Checkbox(state.artworkVisible, null) },
          onClick = {
            actions.toggleArtwork()
            open = false
          },
        )
        HorizontalDivider()
        for ((index, season) in listOf("Summer", "Winter", "Autumn").withIndex()) {
          DropdownMenuItem(
            text = { Text(tr(season)) },
            leadingIcon = {
              Icon(
                when (index) {
                  0 -> Icons.Outlined.Grass
                  1 -> Icons.Outlined.AcUnit
                  else -> Icons.Outlined.Park
                },
                null,
                Modifier.size(19.dp),
              )
            },
            trailingIcon = {
              if (art.set == index + 1 && state.artworkVisible) Icon(Icons.Outlined.Check, null)
            },
            onClick = {
              open = false
              actions.loadArtwork(art.installer, index + 1)
            },
          )
        }
        HorizontalDivider()
      } else {
        Text(
          tr("Choose the GOG installer to load local graphics."),
          Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
          style = MaterialTheme.typography.bodyMedium,
        )
      }
      DropdownMenuItem(
        text = { Text(tr("Change GOG installer…")) },
        leadingIcon = { Icon(Icons.Outlined.FolderOpen, null) },
        onClick = {
          open = false
          actions.loadArtwork(null, art?.set ?: 1)
        },
      )
    }
  }
}

@Composable
internal fun EditorEmblem(compact: Boolean = false) {
  val art = LocalArtwork.current
  val crest = art?.crest
  if (crest != null) {
    androidx.compose.foundation.Canvas(Modifier.size(if (compact) 32.dp else 42.dp)) {
      drawImage(
        crest,
        srcOffset = IntOffset(88, 23),
        srcSize = IntSize(73, 80),
        dstSize = IntSize(size.width.toInt(), size.height.toInt()),
        filterQuality = FilterQuality.Medium,
      )
    }
  } else
    Surface(color = MaterialTheme.colorScheme.primary, shape = MaterialTheme.shapes.medium) {
      Icon(
        Icons.Outlined.Map,
        null,
        Modifier.padding(if (compact) 6.dp else 9.dp).size(if (compact) 19.dp else 23.dp),
        tint = MaterialTheme.colorScheme.onPrimary,
      )
    }
}

@Composable
internal fun WorkspaceIcon(page: WorkspacePage, active: Boolean, compact: Boolean) {
  val sprite = LocalArtwork.current?.navigation?.get(page)
  if (sprite != null)
    Image(
      sprite,
      null,
      Modifier.width(if (compact) 46.dp else 52.dp).aspectRatio(2f),
      filterQuality = FilterQuality.None,
    )
  else
    Icon(
      page.icon(),
      null,
      Modifier.size(if (compact) 21.dp else 19.dp),
      tint = if (active) Color(0xFFAFE4D0) else NavigationMuted,
    )
}

/**
 * Reuse the blank wood or parchment inside a local panel. Always draw over the theme's base color.
 */
internal fun Modifier.artTexture(
  art: ClashArtwork?,
  wood: Boolean = false,
  opacity: Float = .16f,
): Modifier {
  val image = (if (wood) art?.wood else art?.parchment) ?: return this
  val start = if (wood) IntOffset(26, 63) else IntOffset(77, 20)
  val area = if (wood) IntSize(288, 89) else IntSize(124, 69)
  if (image.width < start.x + area.width || image.height < start.y + area.height) return this
  return drawBehind {
    val width = (area.width * 1.6f * density).roundToInt().coerceAtLeast(1)
    val height = (area.height * 1.6f * density).roundToInt().coerceAtLeast(1)
    clipRect {
      for (x in 0 until size.width.toInt() step width) for (y in
        0 until size.height.toInt() step height) {
        val mirrorX = if (x / width % 2 == 0) 1f else -1f
        val mirrorY = if (y / height % 2 == 0) 1f else -1f
        scale(mirrorX, mirrorY, Offset(x + width / 2f, y + height / 2f)) {
          drawImage(image, start, area, IntOffset(x, y), IntSize(width, height), alpha = opacity)
        }
      }
    }
  }
}

internal fun Modifier.mapFrame(art: ClashArtwork?): Modifier {
  val top = art?.frameTop ?: return this
  val bottom = art.frameBottom ?: return this
  if (top.width < 335 || top.height < 243 || bottom.width < 335 || bottom.height < 237) return this
  return drawBehind {
      val half = (size.width / 2f).roundToInt()
      val height = size.height.toInt()
      val border = 16.dp.roundToPx()
      if (half < border * 3 || height < 2 * border) return@drawBehind
      fun DrawScope.edge(image: ImageBitmap, sourceY: Int, targetY: Int) {
        val segment = 64.dp.roundToPx().coerceAtMost(half)
        drawImage(
          image,
          IntOffset(0, sourceY),
          IntSize(128, 16),
          IntOffset(0, targetY),
          IntSize(segment, border / 2),
        )
        drawImage(
          image,
          IntOffset(128, sourceY),
          IntSize(207, 16),
          IntOffset(segment, targetY),
          IntSize(half - segment + 1, border / 2),
        )
      }
      fun DrawScope.side() {
        val mid = height / 2
        drawImage(top, IntOffset(0, 0), IntSize(32, 243), IntOffset.Zero, IntSize(border, mid))
        drawImage(
          bottom,
          IntOffset(0, 0),
          IntSize(32, 237),
          IntOffset(0, mid),
          IntSize(border, height - mid),
        )
        edge(top, 0, 0)
        edge(bottom, 221, height - border / 2)
      }
      side()
      scale(-1f, 1f, Offset(size.width / 2f, 0f)) { side() }
    }
    .padding(horizontal = 16.dp, vertical = 8.dp)
}

internal fun DrawScope.drawClashEntity(
  art: ClashArtwork,
  entity: EntitySnapshot,
  left: Float,
  top: Float,
  cell: Float,
): Boolean {
  val army = entity.id.kind == RecordKind.ARMY
  val type = if (army) entity.units.firstOrNull()?.type ?: return false else entity.type
  return drawStamp(art, PlacementStamp(entity.owner, army, type), left, top, cell)
}

internal fun DrawScope.drawStamp(
  art: ClashArtwork,
  stamp: PlacementStamp,
  left: Float,
  top: Float,
  cell: Float,
): Boolean {
  if (stamp.army) {
    val image = art.figure(stamp.owner, stamp.type) ?: return false
    sprite(image, left, top, cell)
  } else {
    val width = stamp.extent
    for (row in 0 until width) for (col in 0 until width) if (
      art.building(stamp.owner, stamp.type, row, col) == null
    )
      return false
    for (row in 0 until width) for (col in 0 until width) sprite(
      checkNotNull(art.building(stamp.owner, stamp.type, row, col)),
      left + col * cell,
      top + row * cell,
      cell,
    )
  }
  if (cell >= 28f)
    art.flags[stamp.owner]?.let {
      val flagSize = (cell * .26f).coerceIn(11f, 18f)
      sprite(it, left + cell - flagSize, top + 1f, flagSize)
    }
  return true
}

internal fun DrawScope.sprite(image: ImageBitmap, left: Float, top: Float, extent: Float) {
  val x = left.roundToInt()
  val y = top.roundToInt()
  drawImage(
    image,
    dstOffset = IntOffset(x, y),
    dstSize =
      IntSize(
        ((left + extent).roundToInt() - x).coerceAtLeast(1),
        ((top + extent).roundToInt() - y).coerceAtLeast(1),
      ),
    filterQuality = if (extent >= image.width) FilterQuality.None else FilterQuality.Medium,
  )
}
