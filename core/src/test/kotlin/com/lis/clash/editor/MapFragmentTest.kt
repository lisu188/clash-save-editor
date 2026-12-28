package com.lis.clash.editor

import com.lis.clash.SaveFormat as F
import kotlin.test.*

class MapFragmentTest {
  private fun world() =
    SaveDocument.newScenario().apply {
      execute(EditCommand.ConfigurePlayer(0, true, true))
      execute(EditCommand.ConfigurePlayer(1, true, false))
      execute(EditCommand.ResizeMap(30, 18))
    }

  @Test
  fun detachedPasteRemapsFormationsAndRulesAndRestoresBothFilesInOneUndo() {
    val d = world()
    val a = d.execute(EditCommand.CreateArmy(0, 0, 1, 7))!!
    val castle = d.execute(EditCommand.CreateBuilding(0, 2, 0, name = "Zamek"))!!
    d.execute(EditCommand.BuildingScheme(castle, 3))
    d.execute(EditCommand.AddUnit(castle, 1))
    d.execute(EditCommand.AddUnit(a, 31))
    val unit = d.snapshot().entities.first { it.id == a }.units[1].id
    d.execute(EditCommand.SetProperty(unit, "currentHealthPercent", "202"))
    d.execute(EditCommand.PaintTiles(listOf(100), 4, road = 866))
    d.execute(EditCommand.PaintTiles(listOf(1), 752, 728))
    d.execute(EditCommand.SetTrap(101, 2))
    val bytes = d.datBytes()
    val armyOffset = SaveDocument.byteOffset(a)
    bytes.put(armyOffset + 316, 4, 1)
    bytes.put(armyOffset + 320, 4, 10)
    bytes.put(armyOffset + 721, 4, 345)
    bytes.put(SaveDocument.byteOffset(castle) + 463, 4, 345)
    val doc = SaveDocument.fromDat(bytes, d.facBytes())
    val copy = doc.copyRegion(0, 0, 4, 2)
    doc.execute(EditCommand.BuildingScheme(castle, 2))
    doc.execute(EditCommand.Delete(a))
    doc.execute(EditCommand.CreateArmy(7, 3, 0))
    doc.execute(EditCommand.PaintTiles(listOf(100), 0, road = 65535))
    doc.execute(EditCommand.SetTrap(2617, 1))
    val before = doc.datBytes()
    val fac = doc.facBytes()
    val rev = doc.revision
    assertNull(doc.pasteProblem(copy, 16, 26))
    assertEquals(rev, doc.revision)
    assertContentEquals(before, doc.datBytes())
    val result = doc.pasteRegion(copy, 16, 26)
    assertEquals(rev + 1, doc.revision)
    assertEquals(
      setOf(RecordId(RecordKind.ARMY, 1), RecordId(RecordKind.BUILDING, 1)),
      result.toSet(),
    )
    val after = doc.snapshot()
    val army = after.entities.first { it.id == RecordId(RecordKind.ARMY, 1) }
    val keep = after.entities.first { it.id == RecordId(RecordKind.BUILDING, 1) }
    assertEquals(1, army.owner)
    assertEquals(202, army.units[1].health)
    assertEquals("Zamek", keep.name)
    assertEquals(1, keep.units.single().type)
    assertEquals(1, after.tiles[2616].occupancy)
    assertEquals(4, after.tiles[2716].terrain)
    assertEquals(866, after.tiles[2716].road)
    assertEquals(752, after.tiles[2617].terrain)
    assertEquals(728, after.tiles[2617].overlay)
    assertEquals(0, after.tiles[2617].trapMask)
    assertEquals(2, after.tiles[2717].trapMask)
    for (slot in listOf(2816, 2916, 2817, 2917)) assertEquals(32769, after.tiles[slot].occupancy)
    val post = doc.datBytes()
    val rules = doc.facBytes()!!
    assertEquals(0, post.int(SaveDocument.byteOffset(army.id) + 316))
    assertEquals(0, post.int(SaveDocument.byteOffset(army.id) + 721))
    assertEquals(0, post.int(SaveDocument.byteOffset(keep.id) + 463))
    assertTrue("(schemat 0 1 3)" in rules.toString(Charsets.ISO_8859_1))
    assertEquals(0, doc.scenarioReport().errors, doc.validate().toString())
    doc.undo()
    assertContentEquals(before, doc.datBytes())
    assertContentEquals(fac, doc.facBytes())
    doc.redo()
    assertContentEquals(post, doc.datBytes())
    assertContentEquals(rules, doc.facBytes())
  }

  @Test
  fun hiddenLayersAreNeverOverwrittenAndPartialBuildingsAreRefused() {
    val doc = world()
    doc.execute(EditCommand.CreateBuilding(1, 1, 0))
    doc.execute(EditCommand.PaintTiles(listOf(202), road = 949))
    val raw = doc.datBytes()
    raw.put(F.TILE_RECORDS_FILE_OFFSET + 202 * 14, 2, 44)
    val src = SaveDocument.fromDat(raw, doc.facBytes())
    assertFailsWith<IllegalArgumentException> { src.copyRegion(2, 2, 2, 2) }
    assertFailsWith<IllegalArgumentException> { src.copyRegion(0, 0, 4, 4) }
    assertFailsWith<IllegalArgumentException> {
      src.copyRegion(2, 2, 1, 1, MapFragment.Layers(false, false, false, false), emptySet())
    }
    val part = src.copyRegion(2, 2, 1, 1, MapFragment.Layers(false, false, true, false), emptySet())
    doc.execute(EditCommand.PaintTiles(listOf(507), 4))
    doc.execute(EditCommand.SetTrap(507, 3))
    doc.pasteRegion(part, 7, 5)
    val tile = doc.snapshot().tiles[507]
    assertEquals(949, tile.road)
    assertEquals(4, tile.terrain)
    assertEquals(3, tile.trapMask)
    assertEquals(65535, tile.occupancy)
    val rev = doc.revision
    doc.pasteRegion(part, 7, 5)
    assertEquals(rev, doc.revision)
  }

  @Test
  fun previewAndActualFailureMatchAndLeaveNoPartialChangesEvenAfterAllocation() {
    val source = world()
    source.execute(EditCommand.CreateArmy(1, 1, 0))
    source.execute(EditCommand.CreateArmy(1, 2, 1))
    source.execute(EditCommand.PaintTiles(listOf(302), 752))
    val copy = source.copyRegion(1, 1, 3, 2)
    val dest = world()
    dest.execute(EditCommand.CreateArmy(6, 7, 0))
    dest.execute(EditCommand.ConfigurePlayer(1, false, false))
    val dat = dest.datBytes()
    val fac = dest.facBytes()
    val history = dest.history()
    for ((row, col) in listOf(17 to 1, 16 to 28, -1 to 5, 5 to 5, 13 to 17)) {
      val problem = assertNotNull(dest.pasteProblem(copy, row, col))
      assertEquals(
        problem,
        assertFailsWith<IllegalArgumentException> { dest.pasteRegion(copy, row, col) }.message,
      )
      assertContentEquals(dat, dest.datBytes())
      assertContentEquals(fac, dest.facBytes())
      assertEquals(history, dest.history())
    }
    assertFails { source.copyRegion(0, 0, Int.MAX_VALUE, 1) }
    val raw = source.datBytes()
    raw.put(F.MAP_WIDTH_FILE_OFFSET, 4, Int.MIN_VALUE)
    assertFailsWith<IllegalArgumentException> {
      SaveDocument.fromDat(raw, source.facBytes()).copyRegion(1, 1, 1, 1)
    }
    assertFails { SaveDocument.fromDat(dat, null).copyRegion(0, 0, 2, 1) }
  }
}
