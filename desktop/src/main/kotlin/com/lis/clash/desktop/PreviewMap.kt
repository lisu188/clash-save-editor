package com.lis.clash.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lis.clash.editor.rmg.*
import kotlin.math.floor

internal enum class PreviewLayer(val title: String) {
  TERRAIN("Terrain"),
  OBJECTS("Objects"),
  ZONES("Zones"),
}

/** A square window on the map in normalized units. Works at either stride. */
internal data class PreviewCamera(val zoom: Float = 1f, val left: Float = 0f, val top: Float = 0f) {
  fun at(x: Float, y: Float) = Offset(left + x / zoom, top + y / zoom)

  fun move(x: Float, y: Float, target: Float = zoom): PreviewCamera {
    val end = 1f - 1f / target
    return PreviewCamera(target, x.coerceIn(0f, end), y.coerceIn(0f, end))
  }

  fun scale(by: Float, x: Float = .5f, y: Float = .5f): PreviewCamera {
    val newZoom = (zoom * by).coerceIn(1f, 16f)
    val point = at(x, y)
    return move(point.x - x / newZoom, point.y - y / newZoom, newZoom)
  }

  fun focus(x: Float, y: Float): PreviewCamera {
    val point = at(x, y)
    val newZoom = maxOf(zoom, 4f)
    return move(point.x - .5f / newZoom, point.y - .5f / newZoom, newZoom)
  }
}

private val ivory = Color(0xfff4e3ba)
private val ink = Color(0xff231e17)
private val gold = Color(0xffffd247)
private val shrine = Color(0xffafdfff)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PreviewMap(
  preview: RandomPreview,
  layer: PreviewLayer,
  choose: (PreviewLayer) -> Unit,
  modifier: Modifier = Modifier,
) {
  val map = preview.map
  val art = LocalArtwork.current
  val language = LocalLanguage.current
  var camera by remember(preview) { mutableStateOf(PreviewCamera()) }
  var nextCastle by remember(preview) { mutableStateOf(0) }
  var cursor by remember(preview) { mutableStateOf<Offset?>(null) }
  var focused by remember(preview) { mutableStateOf<Place?>(null) }
  fun move(to: PreviewCamera) {
    camera = to
    focused = null
  }
  Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      for (item in PreviewLayer.entries) {
        if (item == PreviewLayer.ZONES && preview.classic == null) continue
        val active = item == layer
        Surface(
          onClick = { choose(item) },
          color = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
          contentColor =
            if (active) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
          shape = RoundedCornerShape(5.dp),
          modifier = Modifier.semantics { selected = active },
        ) {
          Text(
            tr(item.title),
            Modifier.padding(10.dp, 7.dp),
            style = MaterialTheme.typography.labelLarge,
          )
        }
      }
      Spacer(Modifier.weight(1f))
      StudioIconButton("Next starting castle", Icons.Outlined.Flag) {
        val at = map.starts[nextCastle].at
        nextCastle = (nextCastle + 1) % map.starts.size
        val scale = if (map.size == 200) 16f else 8f
        val halfSpan = .5f / scale
        camera =
          camera.move(
            (at.column + 1f) / map.size - halfSpan,
            (at.row + 1f) / map.size - halfSpan,
            scale,
          )
        cursor = null
        focused = at
      }
      StudioIconButton("Zoom out", Icons.Outlined.Remove, camera.zoom > 1f) {
        move(camera.scale(.5f))
      }
      StudioIconButton("Fit map", Icons.Outlined.FitScreen) { move(PreviewCamera()) }
      StudioIconButton("Zoom in", Icons.Outlined.Add, camera.zoom < 16f) {
        move(camera.scale(2f))
      }
    }
    val description = "${tr("Map preview")} · ${map.size} × ${map.size} · ${tr("Seed")} ${map.seed}"
    val at =
      cursor?.let {
        val point = camera.at(it.x, it.y)
        fun index(position: Float) = (position * map.size).toInt().coerceIn(0, map.size - 1)
        Place(index(point.y), index(point.x))
      } ?: focused
    BoxWithConstraints(
      Modifier.fillMaxWidth()
        .weight(1f)
        .background(Color(0xff19251f), RoundedCornerShape(5.dp))
        .artTexture(art, wood = true, opacity = .19f)
        .padding(5.dp),
      contentAlignment = Alignment.Center,
    ) {
      val square = Modifier.size(minOf(maxWidth, maxHeight)).clipToBounds()
      Canvas(
        square
          .border(1.dp, ivory.copy(alpha = .6f))
          .semantics { contentDescription = description }
          .onPointerEvent(PointerEventType.Move) {
            val p = it.changes.first().position
            cursor = Offset(p.x / size.width, p.y / size.height)
          }
          .onPointerEvent(PointerEventType.Exit) { cursor = null }
          .onPointerEvent(PointerEventType.Scroll) {
            val change = it.changes.first()
            val p = change.position
            move(
              camera.scale(
                if (change.scrollDelta.y > 0) .5f else 2f,
                p.x / size.width,
                p.y / size.height,
              ),
            )
            change.consume()
          }
          .pointerInput(preview) {
            detectTapGestures(onDoubleTap = { move(PreviewCamera()) }) {
              move(camera.focus(it.x / size.width, it.y / size.height))
            }
          }
          .pointerInput(preview) {
            detectDragGestures { event, delta ->
              event.consume()
              move(
                camera.move(
                  camera.left - delta.x / size.width / camera.zoom,
                  camera.top - delta.y / size.height / camera.zoom,
                ),
              )
            }
          },
      ) {
        drawPreview(preview, art, layer, camera)
      }
      if (at != null) Canvas(square) { drawInspection(map, at, camera) }
    }
    val info = remember(preview, at, layer, language) { preview.inspect(at, layer, language) }
    Column(Modifier.fillMaxWidth()) {
      Text(
        info.title,
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        info.detail,
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      for ((label, count) in
        listOf(
          "Castles" to map.starts.size,
          "Armies" to map.armies.size,
          "Foundations" to map.sites.size,
          "Temples" to map.temples.size,
          "Treasures" to map.treasures.size,
        )) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(count.toString(), style = MaterialTheme.typography.titleMedium)
          Text(
            tr(label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

/** Mark the same footprint the readout describes without covering its artwork. */
private fun DrawScope.drawInspection(map: GeneratedMap, at: Place, camera: PreviewCamera) {
  val castle = map.starts.find { it.at.covers(at) }
  val anchor = castle?.at ?: map.sites.find { it.covers(at) }
  val origin = anchor ?: at
  val half = if (anchor == null) .5f else 1f
  val cell = size.width * camera.zoom / map.size
  val center =
    Offset(
      (origin.column + half - camera.left * map.size) * cell,
      (origin.row + half - camera.top * map.size) * cell,
    )
  val radius = maxOf(half * cell, if (castle != null) 12.dp.toPx() else 8.dp.toPx())
  val arm = minOf(radius * .6f, 8.dp.toPx())
  fun corners(color: Color, width: Float) {
    for (dx in -1..1 step 2) for (dy in -1..1 step 2) {
      val corner = center + Offset(dx * radius, dy * radius)
      drawLine(color, corner, corner - Offset(dx * arm, 0f), width)
      drawLine(color, corner, corner - Offset(0f, dy * arm), width)
    }
  }
  corners(ink, 3.5.dp.toPx())
  corners(gold, 1.5.dp.toPx())
}

private fun DrawScope.drawPreview(
  preview: RandomPreview,
  art: ClashArtwork?,
  layer: PreviewLayer,
  camera: PreviewCamera,
) {
  val map = preview.map
  val width = size.width * camera.zoom
  val cell = width / map.size
  val dx = -camera.left * width
  val dy = -camera.top * width
  val details = cell >= 13.dp.toPx()
  val objects = layer == PreviewLayer.OBJECTS
  val regions = preview.classic.takeIf { layer == PreviewLayer.ZONES }
  fun point(at: Place, shift: Float = .5f) =
    Offset(dx + (at.column + shift) * cell, dy + (at.row + shift) * cell)

  sprite(preview.overview, dx, dy, width)
  if (regions != null || details && art != null) {
    val rows =
      floor(-dy / cell).toInt().coerceAtLeast(0)..((size.height - dy) / cell)
          .toInt()
          .coerceAtMost(map.size - 1)
    val columns =
      floor(-dx / cell).toInt().coerceAtLeast(0)..((size.width - dx) / cell)
          .toInt()
          .coerceAtMost(map.size - 1)
    for (row in rows) for (column in columns) {
      val i = row * map.size + column
      val x = dx + column * cell
      val y = dy + row * cell
      if (details && art != null) {
        art.tiles[map.terrain(i)]?.let { sprite(it, x, y, cell) }
        art.tiles[map.overlay(i)]?.let { sprite(it, x, y, cell) }
        art.tiles[map.road(i)]?.let { sprite(it, x, y, cell) }
      }
      if (regions != null) {
        val id = regions.zoneAt(i)
        val zone = regions.zones[id]
        val tint =
          zone.player?.let { playerColors[it] } ?: if (zone.kind == ZoneKind.CENTER) gold else ivory
        drawRect(
          tint.copy(alpha = if (zone.kind == ZoneKind.EXPANSION) .27f else .49f),
          Offset(x, y),
          Size(cell + .3f, cell + .3f),
        )
        if (column > 0 && regions.zoneAt(i - 1) != id)
          drawLine(ink, Offset(x, y), Offset(x, y + cell), 1.25.dp.toPx())
        if (row > 0 && regions.zoneAt(i - map.size) != id)
          drawLine(ink, Offset(x, y), Offset(x + cell, y), 1.25.dp.toPx())
      }
    }
  }
  fun dot(at: Place, color: Color, radius: Float) {
    val p = point(at)
    drawCircle(ink, radius + 1.dp.toPx(), p)
    drawCircle(color, radius, p)
  }
  if (objects || details && art == null) {
    for (at in map.treasures) dot(at, gold, if (details) 3.dp.toPx() else 1.65.dp.toPx())
    for (at in map.temples) dot(at, shrine, 3.dp.toPx())
    for (trap in map.traps) dot(trap.at, Color(0xfffa674d), 2.5.dp.toPx())
  }
  for (site in map.sites) {
    if (details && !objects && art != null) continue
    val p = point(site, 1f)
    val half = if (details) 6.dp.toPx() else 3.5.dp.toPx()
    rotate(45f, p) {
      val origin = p - Offset(half, half)
      val extent = Size(2 * half, 2 * half)
      drawRect(ink, origin, extent)
      drawRect(ivory, origin, extent, style = Stroke(1.6.dp.toPx()))
    }
  }
  fun entity(at: Place, owner: Int, army: Boolean, type: Int) {
    val p = point(at, 0f)
    val stamp = PlacementStamp(owner, army, type)
    if (details && art != null && drawStamp(art, stamp, p.x, p.y, cell)) return
    if (army || type == 0) {
      if (objects || details) dot(at, playerColors[owner], 3.dp.toPx())
      return
    }
    val center = point(at, 1f)
    drawCircle(ink, 10.dp.toPx(), center)
    drawCircle(playerColors[owner], 8.dp.toPx(), center)
    drawCircle(ink, 3.8.dp.toPx(), center)
    drawCircle(ivory, 2.4.dp.toPx(), center)
  }
  for (army in map.armies) entity(army.at, army.owner, true, army.units.first())
  for (tower in map.towers) entity(tower.at, tower.owner, false, 0)
  map.starts.forEachIndexed { id, castle -> entity(castle.at, id, false, castle.player.castleType) }
}
