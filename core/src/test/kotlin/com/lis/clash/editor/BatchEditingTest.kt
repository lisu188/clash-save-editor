package com.lis.clash.editor

import kotlin.test.*

class BatchEditingTest {
  @Test
  fun stampChecksUseAllFootprintCellsAndDoNotConsumeHistoryOrRecordSlots() {
    val doc = SaveDocument.newScenario()
    doc.execute(EditCommand.ConfigurePlayer(0, true, true))
    doc.execute(EditCommand.CreateArmy(5, 5, 0))
    val before = doc.datBytes()
    val facts = doc.facBytes()
    val history = doc.history()
    val invalid =
      listOf(
        EditCommand.CreateBuilding(4, 4, 0),
        EditCommand.CreateBuilding(99, 99, 0),
        EditCommand.CreateBuilding(3, 3, 0, name = "Too many letters"),
        EditCommand.CreateArmy(3, 3, 1),
        EditCommand.CreateArmy(3, 3, 0, 35),
      )
    for (command in invalid) {
      val message = doc.creationProblem(command)
      kotlin.test.assertNotNull(message)
      val error = kotlin.test.assertFailsWith<IllegalArgumentException> { doc.execute(command) }
      kotlin.test.assertEquals(message, error.message)
    }
    val valid = EditCommand.CreateBuilding(2, 2, 0)
    kotlin.test.assertNull(doc.creationProblem(valid))
    kotlin.test.assertContentEquals(before, doc.datBytes())
    kotlin.test.assertContentEquals(facts, doc.facBytes())
    kotlin.test.assertEquals(history, doc.history())
    kotlin.test.assertEquals(RecordId(RecordKind.BUILDING, 0), doc.execute(valid))
  }

  private fun draft() =
    SaveDocument.newScenario().apply {
      execute(EditCommand.ConfigurePlayer(0, true, true))
      execute(EditCommand.ConfigurePlayer(1, true, true))
    }

  @Test
  fun movePreviewAgreesWithAtomicCommitAndAllowsTheGroupToVacateItsOwnCells() {
    val doc = draft()
    val a = doc.execute(EditCommand.CreateArmy(5, 5, 0))!!
    val b = doc.execute(EditCommand.CreateBuilding(5, 6, 0))!!
    doc.execute(EditCommand.CreateArmy(7, 7, 1))
    doc.execute(EditCommand.SetTrap(10 * 100 + 5, 1))
    val before = doc.datBytes()
    val revision = doc.revision
    for (moves in
      listOf(
        listOf(EditCommand.Move(a, 5, 6)),
        listOf(EditCommand.Move(a, 7, 7), EditCommand.Move(b, 5, 7)),
        listOf(EditCommand.Move(a, 5, 8), EditCommand.Move(b, 5, 7)),
        listOf(EditCommand.Move(b, 5, 9)),
        listOf(EditCommand.Move(b, 99, 99)),
        listOf(EditCommand.Move(a, 1, 1), EditCommand.Move(a, 2, 2)),
      )) {
      val problem = assertNotNull(doc.placementProblem(moves))
      assertEquals(
        problem,
        assertFailsWith<IllegalArgumentException> { doc.execute(EditCommand.MoveMany(moves)) }
          .message,
      )
      assertContentEquals(before, doc.datBytes())
      assertEquals(revision, doc.revision)
    }
    val valid = listOf(EditCommand.Move(a, 5, 6), EditCommand.Move(b, 5, 7))
    assertNull(doc.placementProblem(valid))
    assertContentEquals(before, doc.datBytes())
    doc.execute(EditCommand.MoveMany(valid))
    assertEquals(revision + 1, doc.revision)
    val map = doc.snapshot()
    assertEquals(65535, map.tiles[505].occupancy)
    assertEquals(0, map.tiles[605].occupancy)
    for (slot in listOf(705, 706, 805, 806)) assertEquals(0x8000, map.tiles[slot].occupancy)
    assertTrue(doc.validate().isEmpty())
    doc.undo()
    assertContentEquals(before, doc.datBytes())
  }

  @Test
  fun lateInvalidCommandRollsBackDatFacAndHistory() {
    val doc = draft()
    val a = doc.execute(EditCommand.CreateArmy(5, 5, 0))!!
    val b = doc.execute(EditCommand.CreateBuilding(8, 8, 1))!!
    val before = doc.datBytes()
    val fac = doc.facBytes()
    val history = doc.history()
    assertFailsWith<IllegalArgumentException> {
      doc.executeAll(
        listOf(
          EditCommand.Delete(b),
          EditCommand.ChangeOwner(a, 1),
          EditCommand.PaintTiles(listOf(508), terrain = 752),
          EditCommand.AdjustUnits(a, morale = 21),
        ),
        "Invalid group",
      )
    }
    assertContentEquals(before, doc.datBytes())
    assertContentEquals(fac, doc.facBytes())
    assertEquals(history, doc.history())
  }

  @Test
  fun bulkChangesPreserveCargoRuntimeBitsAndUnusedSlots() {
    val source = draft()
    val army = source.execute(EditCommand.CreateArmy(5, 5, 0, 1))!!
    source.execute(EditCommand.AddUnit(army, 31))
    val building = source.execute(EditCommand.CreateBuilding(8, 8, 1))!!
    source.execute(EditCommand.AddUnit(building, 5))
    val before = source.datBytes()
    val unit = SaveDocument.byteOffset(army) + 6
    val garrison = SaveDocument.byteOffset(building) + 18
    before[unit + 9] = 20
    before[unit + 12] = 0x9E.toByte()
    before[unit + 31 + 9] = 237.toByte()
    before[garrison + 10] = 89
    val doc = SaveDocument.fromDat(before, source.facBytes())
    doc.executeAll(
      listOf(army, building).map {
        EditCommand.AdjustUnits(it, health = 100, fatigue = 0, morale = 16)
      },
      "Restore troops",
    )
    val expected = before.copyOf()
    expected[unit + 9] = 100
    expected[unit + 11] = 16
    expected[garrison + 10] = 0
    expected[garrison + 11] = 16
    assertContentEquals(expected, doc.datBytes())
    val updated = doc.snapshot().entities.first().units.first()
    assertEquals(2, updated.statusLevel)
    assertEquals(3, updated.orderState)
    assertEquals(0, updated.fatigue)
    assertEquals("Restore troops", doc.history().last().label)
    assertEquals(2, doc.history().size)
    doc.undo()
    assertContentEquals(before, doc.datBytes())
  }

  @Test
  fun historyMarksSavedAndCurrentStepsSupportsBranchingAndKeepsFiftyUndos() {
    val doc = draft()
    doc.markSaved()
    val saved = doc.datBytes()
    doc.execute(EditCommand.CreateArmy(7, 8, 1))
    val last = doc.datBytes()
    doc.goToHistory(2)
    assertFalse(doc.dirty)
    assertContentEquals(saved, doc.datBytes())
    assertTrue(doc.history()[2].saved && doc.history()[2].current)
    assertContains(doc.history().last().label, "7,8")
    doc.goToHistory(3)
    assertContentEquals(last, doc.datBytes())
    doc.goToHistory(1)
    doc.execute(EditCommand.CreateArmy(6, 7, 0))
    assertFalse(doc.canRedo)
    assertEquals(3, doc.history().size)
    assertFailsWith<IllegalArgumentException> { doc.goToHistory(3) }
    repeat(55) { doc.execute(EditCommand.PaintTiles(listOf(100 + it), terrain = 4)) }
    assertEquals(51, doc.history().size)
    doc.goToHistory(0)
    assertFalse(doc.canUndo)
    assertEquals(5, doc.snapshot().tiles.count { it.terrain == 4 })
    doc.goToHistory(50)
    assertFalse(doc.canRedo)
    assertEquals(55, doc.snapshot().tiles.count { it.terrain == 4 })
  }
}
