package com.lis.clash.desktop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.lis.clash.editor.*
import kotlin.test.*

class MinimapTest {
  @Test
  fun clickAndDragUseConventionalScreenAxesWithNonSquareBounds() {
    val projection = MapProjection(200f, 100f, 40, 10)
    val size = IntSize(800, 600)
    assertEquals(Offset(0f, 25f), projection.at(0f, 0f))
    val target = projection.at(17.5f, 6.5f)
    val next = projection.viewportAt(target, MapViewport(40f), size)
    // The physical slot is X * 100 + Y even on a narrow map.
    assertEquals(1706, next.tileAt(400f, 300f, 10, 40))
    assertEquals(1806, next.tileAt(440f, 300f, 10, 40))
    assertEquals(1707, next.tileAt(400f, 340f, 10, 40))
    assertEquals(40f, next.cellSize)
    assertEquals(12f, projection.viewportAt(target, MapViewport(2f), size).cellSize)
  }

  @Test
  fun concentrationsCountArmyUnitsPerOwnerAndSectorWithoutGarrisons() {
    val doc = SaveDocument.newScenario()
    doc.execute(EditCommand.ConfigurePlayer(0, true, true))
    doc.execute(EditCommand.ConfigurePlayer(1, true, true))
    val army = doc.execute(EditCommand.CreateArmy(3, 3, 0))!!
    doc.execute(EditCommand.AddUnit(army, 1))
    doc.execute(EditCommand.CreateArmy(5, 5, 0))
    doc.execute(EditCommand.CreateArmy(6, 6, 1))
    doc.execute(EditCommand.CreateArmy(8, 3, 0))
    val building = doc.execute(EditCommand.CreateBuilding(10, 10, 1))!!
    doc.execute(EditCommand.AddUnit(building, 5))
    val groups = forceClusters(doc.snapshot().entities)
    assertEquals(3, groups.size)
    assertEquals(3, groups.first().units)
    assertEquals(1, groups.single { it.owner == 1 }.units)
    assertEquals(5, groups.sumOf { it.units })
  }
}
