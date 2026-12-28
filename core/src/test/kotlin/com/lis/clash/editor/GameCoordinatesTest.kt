package com.lis.clash.editor

import com.lis.clash.SaveFormat as F
import kotlin.test.*

class GameCoordinatesTest {
  @Test
  fun compassStartsAndStoneRoadsMatchTheOriginalGame() {
    val sides = listOf("North", "South", "East", "West", "Center").map { StartingSide(it) }
    val doc = ScenarioPlan("Five houses", ScenarioTemplate.CUSTOM, 100, 100, sides).create()
    val dat = doc.datBytes()
    // The third start is northeast. Clash draws the first position field across the screen.
    val army = F.ARMY_RECORDS_FILE_OFFSET + 2 * F.ARMY_RECORD_SIZE
    assertEquals(95, dat.signed16(army))
    assertEquals(3, dat.signed16(army + 2))
    val castle = F.BUILDING_RECORDS_FILE_OFFSET + 2 * F.BUILDING_RECORD_SIZE
    assertEquals(96, dat.u8(castle))
    assertEquals(2, dat.u8(castle + 1))
    fun road(x: Int, y: Int) = dat.u16(F.TILE_RECORDS_FILE_OFFSET + 14 * (x * 100 + y) + 4)
    for (x in 5 until 95) assertEquals(867, road(x, 3))
    for (y in 4 until 96) assertEquals(866, road(95, y))
    assertEquals(870, road(95, 3))
    assertEquals(871, road(4, 50))
    val snapshot = SaveDocument.fromDat(dat, doc.facBytes()).snapshot()
    val tile = snapshot.tiles[9503]
    assertEquals(3, tile.row)
    assertEquals(95, tile.column)
    assertEquals(2, tile.occupancy)
    assertEquals(2, snapshot.entities.single { it.row == 3 && it.column == 95 }.owner)
    assertEquals(32770, snapshot.tiles[9703].occupancy)
  }

  @Test
  fun eachStartingViewShowsItsOwnForcesIncludingTheFirstHumanAfterACpuPlayer() {
    val plan =
      ScenarioPlan(
        "Mirror",
        ScenarioTemplate.MIRRORED,
        100,
        100,
        listOf(StartingSide("West", human = false), StartingSide("East")),
      )
    val doc = plan.create()
    val dat = doc.datBytes()
    assertEquals(0, dat.int(F.PLAYER_RECORDS_FILE_OFFSET + 15))
    assertEquals(47, dat.int(F.PLAYER_RECORDS_FILE_OFFSET + 19))
    assertEquals(91, dat.int(F.PLAYER_RECORDS_FILE_OFFSET + F.PLAYER_RECORD_SIZE + 15))
    assertEquals(47, dat.int(F.PLAYER_RECORDS_FILE_OFFSET + F.PLAYER_RECORD_SIZE + 19))
    assertEquals(91, dat.int(F.MAP_VIEW_LEFT_FILE_OFFSET))
    assertEquals(47, dat.int(F.MAP_VIEW_TOP_FILE_OFFSET))
    assertEquals(1, dat.int(F.VIEWED_PLAYER_FILE_OFFSET))
    assertEquals(1, dat.int(F.TURN_OWNER_FILE_OFFSET))
    doc.undo()
    assertContentEquals(SaveDocument.newScenario("Mirror").datBytes(), doc.datBytes())
  }

  @Test
  fun editingOneOffDiagonalCellKeepsItsPhysicalIdAndFactCoordinates() {
    val doc = SaveDocument.newScenario()
    doc.execute(EditCommand.ConfigurePlayer(0, true, true))
    doc.execute(EditCommand.ResizeMap(40, 24))
    val original = doc.datBytes()
    assertEquals(40, original.int(140016))
    assertEquals(24, original.int(140020))
    val slot = 3923
    doc.execute(EditCommand.SetTrap(slot, 1))
    assertEquals(1, doc.datBytes().u8(F.TRAP_MASK_RECORDS_FILE_OFFSET + slot))
    assertTrue("(pulapka 39 23)" in doc.facBytes()!!.toString(Charsets.ISO_8859_1))
    assertFails { doc.execute(EditCommand.SetTrap(2339, 1)) }
    val cells = doc.copyRegion(23, 39, 1, 1)
    assertEquals(1, cells.cells.single().trap)
    doc.undo()
    assertContentEquals(original, doc.datBytes())
  }
}
