package com.lis.clash.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.lis.clash.editor.DocumentSnapshot
import com.lis.clash.editor.TileSnapshot
import com.lis.clash.mapColumn
import com.lis.clash.mapRow
import com.lis.clash.toIndex

internal enum class BrushShape(val label: String, val icon: ImageVector) {
  SQUARE("Square brush", Icons.Outlined.CropSquare),
  ROUND("Round brush", Icons.Outlined.RadioButtonUnchecked),
}

internal enum class BrushMode(val label: String, val icon: ImageVector) {
  DRAW("Freehand", Icons.Outlined.Brush),
  RECTANGLE("Rectangle", Icons.Outlined.CropSquare),
  FILL("Flood fill", Icons.Outlined.FormatColorFill),
  REPLACE("Replace matching", Icons.Outlined.FindReplace),
  SAMPLE("Eyedropper", Icons.Outlined.Colorize),
}

internal fun MapTool.valueAt(tile: TileSnapshot): Int =
  when (this) {
    MapTool.TERRAIN -> tile.terrain
    MapTool.OVERLAY -> tile.overlay
    MapTool.ROAD -> tile.road
    MapTool.TRAP -> tile.trapMask
    MapTool.SELECT -> error("Select has no paint layer")
  }

internal fun rectangleSlots(first: Int, last: Int): Set<Int> = buildSet {
  val rows = minOf(mapRow(first), mapRow(last))..maxOf(mapRow(first), mapRow(last))
  val cols = minOf(mapColumn(first), mapColumn(last))..maxOf(mapColumn(first), mapColumn(last))
  for (row in rows) for (col in cols) add(toIndex(row, col))
}

/** A stroke always reads the layer as it was at pointer down. Only release commits the edit. */
internal class BrushGrid(
  private val snapshot: DocumentSnapshot,
  private val layer: MapTool,
  val mode: BrushMode,
  private val diameter: Int,
  private val shape: BrushShape = BrushShape.SQUARE,
) {
  private val columns = snapshot.mapWidth.coerceIn(1, 100)
  private val rows = snapshot.mapHeight.coerceIn(1, 100)

  fun expand(centers: Set<Int>): Set<Int> {
    if (diameter == 1) return centers
    val radius = diameter / 2
    return buildSet {
      for (slot in centers) {
        val row = mapRow(slot)
        val col = mapColumn(slot)
        for (r in maxOf(0, row - radius)..minOf(rows - 1, row + radius)) for (c in
          maxOf(0, col - radius)..minOf(columns - 1, col + radius)) {
          // Round off the corners of a square footprint, even for a 3-cell brush.
          val dy = r - row
          val dx = c - col
          if (shape == BrushShape.SQUARE || dx * dx + dy * dy <= radius * radius + radius / 2)
            add(toIndex(r, c))
        }
      }
    }
  }

  fun cells(start: Int, end: Int = start): Set<Int> =
    when (mode) {
      BrushMode.DRAW -> expand(setOf(start))
      BrushMode.RECTANGLE -> rectangleSlots(start, end)
      BrushMode.SAMPLE -> setOf(start)
      BrushMode.REPLACE -> {
        val target = layer.valueAt(snapshot.tiles[start])
        buildSet {
          for (row in 0 until rows) for (col in 0 until columns) {
            val slot = toIndex(row, col)
            if (layer.valueAt(snapshot.tiles[slot]) == target) add(slot)
          }
        }
      }
      BrushMode.FILL -> {
        val target = layer.valueAt(snapshot.tiles[start])
        val cells = linkedSetOf<Int>()
        val pending = ArrayDeque<Int>()
        fun visit(slot: Int) {
          if (layer.valueAt(snapshot.tiles[slot]) == target && cells.add(slot))
            pending.addLast(slot)
        }
        visit(start)
        while (pending.isNotEmpty()) {
          val slot = pending.removeFirst()
          if (mapRow(slot) > 0) visit(slot - 1)
          if (mapRow(slot) + 1 < rows) visit(slot + 1)
          if (mapColumn(slot) > 0) visit(slot - 100)
          if (mapColumn(slot) + 1 < columns) visit(slot + 100)
        }
        cells
      }
    }
}

@Composable
internal fun BrushMenu(state: EditorState) {
  var expanded by remember(state.busy) { mutableStateOf(false) }
  val mode = state.brushMode
  Box {
    FilledTonalButton(
      onClick = { expanded = true },
      enabled = !state.busy,
      contentPadding = PaddingValues(horizontal = 8.dp),
      modifier = Modifier.height(32.dp),
    ) {
      Icon(mode.icon, tr("Brush mode"), Modifier.size(17.dp))
      if (mode == BrushMode.DRAW)
        Text(
          "${state.brushSize}×",
          Modifier.padding(start = 5.dp),
          style = MaterialTheme.typography.labelMedium,
        )
      Icon(Icons.Outlined.ExpandMore, null, Modifier.size(16.dp))
    }
    DropdownMenu(expanded, { expanded = false }, Modifier.width(258.dp)) {
      Text(
        tr("BRUSH MODE"),
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      for (item in BrushMode.entries) {
        DropdownMenuItem(
          text = { Text(tr(item.label)) },
          leadingIcon = { Icon(item.icon, null, Modifier.size(19.dp)) },
          trailingIcon = {
            if (item == mode) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp))
          },
          onClick = {
            state.brushMode = item
            expanded = false
          },
        )
      }
      HorizontalDivider(Modifier.padding(vertical = 4.dp))
      Text(
        tr("FREEHAND SIZE"),
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        for (size in listOf(1, 3, 5, 7, 9)) {
          FilledTonalIconToggleButton(
            checked = state.brushSize == size && mode == BrushMode.DRAW,
            onCheckedChange = {
              state.brushSize = size
              state.brushMode = BrushMode.DRAW
              expanded = false
            },
            modifier = Modifier.size(40.dp),
          ) {
            Text("${size}×${size}", style = MaterialTheme.typography.labelMedium)
          }
        }
      }
    }
  }
}
