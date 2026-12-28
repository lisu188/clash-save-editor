package com.lis.clash.desktop

import androidx.compose.runtime.*
import com.lis.clash.editor.*
import kotlinx.coroutines.*

internal data class PasteCheck(val problem: String?)

/**
 * Only the pointer preview runs in the background. The actual click validates the live document.
 */
@Composable
internal fun checkPaste(
  document: SaveDocument,
  revision: Long,
  part: MapFragment?,
  slot: Int?,
): PasteCheck? {
  if (part == null) return null
  val source = remember(document, revision) { document.detachedCopy() }
  if (slot == null) return null
  return key(source, part, slot) {
    val result by
      produceState<PasteCheck?>(null) {
        delay(30)
        value =
          withContext(Dispatchers.Default) {
            PasteCheck(source.pasteProblem(part, slot / 100, slot % 100))
          }
      }
    result
  }
}

internal fun MapFragment.previewTile(tile: TileSnapshot, anchor: Int): TileSnapshot {
  val y = tile.row - anchor / 100
  val x = tile.column - anchor % 100
  if (y !in 0 until rows || x !in 0 until columns) return tile
  val cell = cells[y * columns + x]
  return tile.copy(
    terrain = cell.terrain ?: tile.terrain,
    overlay = cell.overlay ?: tile.overlay,
    road = cell.road ?: tile.road,
    trapMask = cell.trap ?: tile.trapMask,
  )
}
