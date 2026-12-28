package com.lis.clash.desktop

import com.lis.clash.editor.*
import kotlin.test.*

class MapBrushToolsTest {
  @Test
  fun paintedGroundStaysDistinctAtMinimapScaleAndMatchesThePalette() {
    val terrain = mapBrushes.filter { it.tool == MapTool.TERRAIN }
    val doc = SaveDocument.newScenario()
    terrain.forEachIndexed { index, brush ->
      doc.execute(EditCommand.PaintTiles(listOf(index), terrain = brush.value.toInt()))
    }
    val tiles = doc.snapshot().tiles
    val colors = terrain.indices.map { index -> terrainColor(tiles[index].terrain) }
    assertEquals(terrain.map { it.color }, colors)
    assertEquals(terrain.size, colors.distinct().size)
    assertNotEquals(terrainColor(0), terrainColor(4))
  }

  @Test
  fun fillsAndReplacementsCompareOnlyTheActiveLayerAndRespectPhysicalStride() {
    val doc = SaveDocument.newScenario()
    doc.execute(EditCommand.PaintTiles(listOf(2, 102, 202, 302), terrain = 4))
    doc.execute(EditCommand.PaintTiles(listOf(101, 102, 103, 204), road = 866))
    val scene = doc.snapshot().copy(mapWidth = 4, mapHeight = 5)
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
  fun placementLayerMatchesValidationForOneCellAcrossGroundSitesTrapsAndOccupancy() {
    val doc = SaveDocument.newScenario()
    doc.execute(EditCommand.ConfigurePlayer(0, true, true))
    doc.execute(EditCommand.CreateArmy(0, 0, 0))
    doc.execute(EditCommand.PaintTiles(listOf(1), overlay = 728))
    doc.execute(EditCommand.PaintTiles(listOf(2), terrain = 752))
    doc.execute(EditCommand.SetTrap(3, 1))
    doc.execute(EditCommand.PaintTiles(listOf(4), terrain = 707))
    doc.execute(EditCommand.PaintTiles(listOf(5), road = 866))
    val cells = doc.snapshot().tiles
    for (i in 0..6) {
      assertEquals(
        doc.creationProblem(EditCommand.CreateArmy(i, 0, 0)) == null,
        cells[i].placementBlock() == null,
      )
    }
  }

  @Test
  fun roadThumbnailsCoverEveryPaintableIdWithTheCorrectEnds() {
    val roads = TileEditingPolicy.roadIds.filter { it != 65535 }
    assertEquals(roads.size, roads.map(::roadEdges).toSet().size)
    assertTrue(roads.all { roadEdges(it).isNotBlank() })
    assertEquals("S", roadEdges(949))
    assertEquals("W", roadEdges(951))
    assertEquals("NWSE", roadEdges(872))
    assertEquals("", roadEdges(65535))
  }

  @Test
  fun brushExpansionClipsAtAllFourEdgesWithoutWrapping() {
    val scene = SaveDocument.newScenario().snapshot().copy(mapWidth = 3, mapHeight = 5)
    val brush = BrushGrid(scene, MapTool.TERRAIN, BrushMode.DRAW, 3)
    assertEquals(setOf(0, 1, 100, 101), brush.cells(0))
    assertEquals(setOf(103, 104, 203, 204), brush.cells(204))
    assertEquals(15, brush.expand(setOf(101, 102, 103)).size)
    val big = BrushGrid(scene, MapTool.TERRAIN, BrushMode.DRAW, 9)
    assertEquals(15, big.cells(0).size)
  }

  @Test
  fun roundBrushClipsAtMapEdgesAndExpandsEveryStepOfAStroke() {
    val scene = SaveDocument.newScenario().snapshot().copy(mapWidth = 8, mapHeight = 9)
    fun brush(size: Int) = BrushGrid(scene, MapTool.TERRAIN, BrushMode.DRAW, size, BrushShape.ROUND)
    assertEquals(setOf(0, 1, 100), brush(3).cells(0))
    assertEquals(setOf(607, 606, 608, 507, 707), brush(3).cells(607))
    assertEquals(setOf(708, 608, 707), brush(3).cells(708))
    assertEquals(21, brush(5).cells(404).size)
    assertEquals(brush(5).cells(404) + brush(5).cells(405), brush(5).expand(setOf(404, 405)))
    assertTrue(brush(9).expand(setOf(0, 708)).all { it / 100 < 8 && it % 100 < 9 })
  }

  @Test
  fun fillNeverConnectsEndOfColumnToStartOfNextColumn() {
    val doc = SaveDocument.newScenario()
    doc.execute(EditCommand.PaintTiles(listOf(99, 100), terrain = 4))
    val grid = BrushGrid(doc.snapshot(), MapTool.TERRAIN, BrushMode.FILL, 1)
    assertEquals(setOf(99), grid.cells(99))
    assertEquals(9998, grid.cells(0).size)
  }
}
