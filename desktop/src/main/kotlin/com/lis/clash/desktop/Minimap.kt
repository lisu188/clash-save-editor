package com.lis.clash.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.lis.clash.editor.*
import com.lis.clash.toIndex
import kotlin.math.min
import kotlin.math.sqrt

internal data class MapProjection(
  val width: Float,
  val height: Float,
  val columns: Int,
  val rows: Int,
) {
  val unit = min(width / columns, height / rows)
  val x = (width - columns * unit) / 2
  val y = (height - rows * unit) / 2

  fun at(column: Float, row: Float) = Offset(x + column * unit, y + row * unit)

  fun viewportAt(cursor: Offset, viewport: MapViewport, canvas: IntSize): MapViewport {
    val column = ((cursor.x - x) / unit).coerceIn(0f, columns.toFloat())
    val row = ((cursor.y - y) / unit).coerceIn(0f, rows.toFloat())
    val cell = maxOf(viewport.cellSize, 12f)
    return MapViewport(cell, canvas.width / 2f - column * cell, canvas.height / 2f - row * cell)
  }
}

internal data class ForceCluster(val owner: Int, val column: Float, val row: Float, val units: Int)

internal fun forceClusters(entities: List<EntitySnapshot>): List<ForceCluster> =
  entities
    .filter { it.id.kind == RecordKind.ARMY && it.units.isNotEmpty() }
    .groupBy { Triple(it.owner, it.row / 8, it.column / 8) }
    .map { (key, armies) ->
      val count = armies.sumOf { it.units.size }
      ForceCluster(
        key.first,
        armies.sumOf { it.column * it.units.size }.toFloat() / count + .5f,
        armies.sumOf { it.row * it.units.size }.toFloat() / count + .5f,
        count,
      )
    }
    .sortedByDescending { it.units }

@Composable
internal fun Minimap(
  state: EditorState,
  viewport: MapViewport,
  canvasSize: IntSize,
  modifier: Modifier,
  move: (MapViewport) -> Unit,
) {
  val snapshot = state.snapshot
  val rows = snapshot.mapHeight.coerceIn(1, 100)
  val columns = snapshot.mapWidth.coerceIn(1, 100)
  val entities =
    remember(snapshot, state.ownerFilter, state.showArmies, state.showBuildings) {
      snapshot.entities.filter {
        it.row in 0 until rows &&
          it.column in 0 until columns &&
          (state.ownerFilter == null || state.ownerFilter == it.owner) &&
          if (it.id.kind == RecordKind.ARMY) state.showArmies else state.showBuildings
      }
    }
  val clusters = remember(entities) { forceClusters(entities) }
  val current by rememberUpdatedState(viewport)
  val onMove by rememberUpdatedState(move)
  val forces = state.minimapForces
  Surface(
    modifier.fillMaxWidth(),
    color = MaterialTheme.colorScheme.surface.copy(alpha = .97f),
    shape = RoundedCornerShape(3.dp),
    shadowElevation = 4.dp,
  ) {
    Column(Modifier.padding(6.dp)) {
      Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
          tr(if (forces) "Forces" else "Owners"),
          Modifier.weight(1f).padding(start = 4.dp),
          style = MaterialTheme.typography.labelMedium,
          maxLines = 1,
        )
        IconButton(onClick = { state.minimapForces = !forces }, modifier = Modifier.size(28.dp)) {
          Icon(
            if (forces) Icons.Outlined.Flag else Icons.Outlined.Groups,
            tr(if (forces) "Show ownership" else "Show army concentrations"),
            Modifier.size(17.dp),
          )
        }
        IconButton(onClick = { state.showMinimap = false }, modifier = Modifier.size(28.dp)) {
          Icon(Icons.Outlined.Close, tr("Close minimap"), Modifier.size(15.dp))
        }
      }
      fun navigate(point: Offset, size: IntSize) {
        if (size.width > 0 && size.height > 0)
          onMove(
            MapProjection(size.width.toFloat(), size.height.toFloat(), columns, rows)
              .viewportAt(point, current, canvasSize),
          )
      }
      Canvas(
        Modifier.fillMaxWidth()
          .aspectRatio((columns.toFloat() / rows).coerceIn(1f, 2f))
          .background(Color(0xFF1F261C))
          .semantics {
            contentDescription = state.language.text("Minimap · click or drag to navigate")
          }
          .pointerInput(rows, columns, canvasSize) { detectTapGestures { navigate(it, size) } }
          .pointerInput(rows, columns, canvasSize) {
            detectDragGestures { event, _ ->
              event.consume()
              navigate(event.position, size)
            }
          },
      ) {
        val projection = MapProjection(size.width, size.height, columns, rows)
        val cell = projection.unit
        val origin = projection.at(0f, 0f)
        val corner = projection.at(columns.toFloat(), rows.toFloat())
        clipRect(origin.x, origin.y, corner.x, corner.y) {
          for (row in 0 until rows) for (col in 0 until columns) {
            val tile = snapshot.tiles[toIndex(row, col)]
            val color =
              if (state.showRoads && tile.road != 65535) Color(0xFFBBAB83)
              else terrainColor(tile.terrain)
            drawRect(
              color,
              projection.at(col.toFloat(), row.toFloat()),
              Size(cell + .3f, cell + .3f),
            )
          }
          if (forces) {
            drawRect(Color.Black.copy(alpha = .24f))
            for (cluster in clusters) {
              val center = projection.at(cluster.column, cluster.row)
              val color = playerColors.getOrElse(cluster.owner) { Color.LightGray }
              val radius = (2f + sqrt(cluster.units.toFloat()) * 1.6f).coerceAtMost(14f) * density
              drawCircle(color.copy(alpha = .48f), radius, center)
              drawCircle(color, radius, center, style = Stroke(1.dp.toPx()))
              drawCircle(color, 1.4.dp.toPx(), center)
            }
          } else
            for (entity in entities) {
              val building = entity.id.kind == RecordKind.BUILDING
              val offset = if (building && entity.type in 1..2) 1f else .5f
              val center = projection.at(entity.column + offset, entity.row + offset)
              val color = playerColors.getOrElse(entity.owner) { Color.LightGray }
              val radius = 2.3.dp.toPx()
              if (building) {
                drawRect(
                  Color.Black,
                  center - Offset(radius + 1, radius + 1),
                  Size(radius * 2 + 2, radius * 2 + 2),
                )
                drawRect(color, center - Offset(radius, radius), Size(radius * 2, radius * 2))
              } else {
                drawCircle(Color.Black, radius + 1, center)
                drawCircle(color, radius, center)
              }
            }
          val topLeft =
            projection.at(-viewport.x / viewport.cellSize, -viewport.y / viewport.cellSize)
          val box =
            Size(
              canvasSize.width * cell / viewport.cellSize,
              canvasSize.height * cell / viewport.cellSize,
            )
          drawRect(Color.Black.copy(alpha = .5f), topLeft, box, style = Stroke(3.dp.toPx()))
          drawRect(Color.White, topLeft, box, style = Stroke(1.dp.toPx()))
        }
      }
    }
  }
}
