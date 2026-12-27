package com.lis.clash.desktop

import com.lis.clash.editor.*
import kotlin.test.*

class MapBrushToolsTest {
  @Test
  fun fillsAndReplacementsCompareOnlyTheActiveLayerAndRespectPhysicalStride() {
    val doc = SaveDocument.newScenario()
    doc.execute(EditCommand.PaintTiles(listOf(2, 102, 202, 302), terrain = 4))
    doc.execute(EditCommand.PaintTiles(listOf(101, 102, 103, 204), road = 866))
    val scene = doc.snapshot().copy(mapWidth = 5, mapHeight = 4)
    fun cells(mode: BrushMode, layer: MapTool, seed: Int, end: Int = seed) =
      BrushGrid(scene, layer, mode, 1).cells(seed, end)
    assertEquals(
      setOf(0, 1, 100, 101, 200, 201, 300, 301),
      cells(BrushMode.FILL, MapTool.TERRAIN, 0),
    )
    assertEquals(setOf(101, 102, 103), cells(BrushMode.FILL, MapTool.ROAD, 101))
    assertEquals(setOf(101, 102, 103, 204), cells(BrushMode.REPLACE, MapTool.ROAD, 101))
    assertEquals(16, cells(BrushMode.REPLACE, MapTool.TERRAIN, 0).size)
    assertEquals(
      setOf(101, 102, 103, 201, 202, 203),
      cells(BrushMode.RECTANGLE, MapTool.TERRAIN, 203, 101),
    )
    assertEquals(setOf(203), cells(BrushMode.SAMPLE, MapTool.TERRAIN, 203))
    assertEquals(866, MapTool.ROAD.valueAt(scene.tiles[101]))
    assertEquals(65535, MapTool.OVERLAY.valueAt(scene.tiles[101]))
  }

  @Test
  fun brushExpansionClipsAtAllFourEdgesWithoutWrapping() {
    val scene = SaveDocument.newScenario().snapshot().copy(mapWidth = 5, mapHeight = 3)
    val brush = BrushGrid(scene, MapTool.TERRAIN, BrushMode.DRAW, 3)
    assertEquals(setOf(0, 1, 100, 101), brush.cells(0))
    assertEquals(setOf(103, 104, 203, 204), brush.cells(204))
    assertEquals(15, brush.expand(setOf(101, 102, 103)).size)
    val big = BrushGrid(scene, MapTool.TERRAIN, BrushMode.DRAW, 9)
    assertEquals(15, big.cells(0).size)
  }

  @Test
  fun fillNeverConnectsEndOfRowToStartOfNextRow() {
    val doc = SaveDocument.newScenario()
    doc.execute(EditCommand.PaintTiles(listOf(99, 100), terrain = 4))
    val grid = BrushGrid(doc.snapshot(), MapTool.TERRAIN, BrushMode.FILL, 1)
    assertEquals(setOf(99), grid.cells(99))
    assertEquals(9998, grid.cells(0).size)
  }
}
