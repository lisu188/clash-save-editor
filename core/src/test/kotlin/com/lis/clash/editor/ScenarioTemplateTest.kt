package com.lis.clash.editor

import com.lis.clash.SaveFormat as F
import kotlin.test.*

class ScenarioTemplateTest {
  @Test
  fun allLayoutsRoundTripAsRectanglesWithFixedStrideAndValidCompanions() {
    for ((i, template) in ScenarioTemplate.entries.withIndex()) {
      val n =
        when (template) {
          ScenarioTemplate.CORNERS -> 4
          ScenarioTemplate.CUSTOM -> 5
          else -> 2
        }
      val sides = List(n) { StartingSide("Side $it", human = it != 1) }
      val columns = if (template == ScenarioTemplate.CUSTOM) 16 else 52
      val rows = if (columns == 16) 16 else 37
      val doc = ScenarioPlan("Test", template, columns, rows, sides, sand = i % 2 == 1).create()
      val b = doc.datBytes()
      assertEquals(F.DAT_SIZE, b.size)
      assertEquals(columns, b.int(F.MAP_WIDTH_FILE_OFFSET))
      assertEquals(rows, b.int(F.MAP_HEIGHT_FILE_OFFSET))
      val loaded = SaveDocument.fromDat(b, doc.facBytes())
      val report = loaded.scenarioReport()
      assertEquals(0, report.errors)
      assertEquals(n, report.players.size)
      assertTrue(
        report.players.all {
          it.treasury == 200L && it.population == 100 && it.troops == 1 && it.buildings == 1
        },
      )
      assertTrue(
        loaded
          .snapshot()
          .tiles
          .filter { it.road != 65535 }
          .all { it.row < rows && it.column < columns },
      )
      if (template == ScenarioTemplate.MIRRORED) {
        val armies = loaded.snapshot().entities.filter { it.id.kind == RecordKind.ARMY }
        assertEquals(columns - 1, armies.sumOf { it.column })
        assertEquals(1, armies.map { it.row }.distinct().size)
      }
      doc.undo()
      assertContentEquals(SaveDocument.newScenario("Test").datBytes(), doc.datBytes())
      doc.redo()
      assertContentEquals(b, doc.datBytes())
    }
  }

  @Test
  fun originalLoadFailurePromptsForExpansionAndLeavesEveryOtherByteUntouched() {
    val doc =
      ScenarioPlan(
          "River crossing",
          ScenarioTemplate.MIRRORED,
          24,
          40,
          listOf(StartingSide("West"), StartingSide("East")),
        )
        .create()
    val dat = doc.datBytes()
    val fac = doc.facBytes()
    assertTrue(doc.validate().isEmpty())
    val issues = doc.validate(true)
    assertEquals(1, issues.size)
    assertEquals(IssueSeverity.WARNING, issues.single().severity)
    assertTrue("100 × 100" in issues.single().message)
    doc.execute(EditCommand.ResizeMap(100, 100))
    assertTrue(doc.validate(true).isEmpty())
    val expanded = doc.datBytes()
    assertEquals(listOf(140016, 140020), dat.indices.filter { dat[it] != expanded[it] })
    assertContentEquals(fac, doc.facBytes())
    doc.undo()
    assertContentEquals(dat, doc.datBytes())
    assertContentEquals(fac, doc.facBytes())
  }

  @Test
  fun cropKeepsDormantTilesAndRejectsReferencesInBothDimensions() {
    val original = SaveDocument.newScenario()
    original.execute(EditCommand.ConfigurePlayer(0, true, true))
    original.execute(EditCommand.CreateBuilding(6, 16, 0))
    original.execute(EditCommand.CreateArmy(13, 2, 0))
    original.execute(EditCommand.PaintTiles(listOf(5555), road = 866))
    val dat = original.datBytes()
    dat.put(F.MAP_VIEW_LEFT_FILE_OFFSET, 4, 50)
    val doc = SaveDocument.fromDat(dat, original.facBytes())
    for (cmd in
      listOf(
        EditCommand.ResizeMap(17, 20),
        EditCommand.ResizeMap(20, 13),
        EditCommand.ResizeMap(0, 1),
        EditCommand.ResizeMap(101, 2),
      )) {
      assertFails { doc.execute(cmd) }
      assertContentEquals(dat, doc.datBytes())
    }
    doc.execute(EditCommand.ResizeMap(18, 14))
    assertEquals(0, doc.datBytes().int(F.MAP_VIEW_LEFT_FILE_OFFSET))
    assertEquals(866, doc.snapshot().tiles[5555].road)
    doc.undo()
    assertContentEquals(dat, doc.datBytes())
    assertContentEquals(original.facBytes(), doc.facBytes())
    for (slot in listOf(2020, 1015, 1910)) {
      val draft = doc.detachedCopy()
      draft.execute(EditCommand.SetTrap(slot, 1))
      assertFails { draft.execute(EditCommand.ResizeMap(18, 14)) }
      draft.undo()
      draft.execute(EditCommand.PaintTiles(listOf(slot), terrain = 752))
      assertFails { draft.execute(EditCommand.ResizeMap(18, 14)) }
    }
    for (offset in
      listOf(
        F.ARMY_RECORDS_FILE_OFFSET + 316,
        F.PORT_ROW_FILE_OFFSET,
        F.PLAYER_RECORDS_FILE_OFFSET + 1357,
      )) {
      val changed = dat.copyOf()
      changed.put(offset, 4, 1)
      changed.put(offset + 4, 4, 35)
      val test = SaveDocument.fromDat(changed, doc.facBytes())
      assertFails { test.execute(EditCommand.ResizeMap(18, 14)) }
      assertContentEquals(changed, test.datBytes())
    }
  }

  @Test
  fun buildingSchemeSurvivesTransferAndCloningAndInvalidNamesNeverAllocate() {
    val doc = SaveDocument.newScenario()
    doc.execute(EditCommand.ConfigurePlayer(0, true, true))
    doc.execute(EditCommand.ConfigurePlayer(1, true, false))
    val id = doc.execute(EditCommand.CreateBuilding(15, 15, 0))!!
    val baseline = doc.facBytes()
    doc.execute(EditCommand.BuildingScheme(id, 2))
    val rev = doc.revision
    doc.execute(EditCommand.BuildingScheme(id, 2))
    assertEquals(rev, doc.revision)
    assertFails { doc.execute(EditCommand.BuildingScheme(id, 4)) }
    assertFails { doc.execute(EditCommand.TurnPlayers(4, 4)) }
    doc.execute(EditCommand.ChangeOwner(id, 1))
    val second = doc.execute(EditCommand.Clone(id, 9, 13))!!
    fun facts() = doc.facBytes()!!.toString(Charsets.ISO_8859_1)
    assertTrue("(schemat 1 0 2)" in facts())
    assertTrue("(schemat 1 1 2)" in facts())
    doc.execute(EditCommand.BuildingScheme(second, null))
    assertFalse("(schemat 1 1 2)" in facts())
    repeat(4) { doc.undo() }
    assertContentEquals(baseline, doc.facBytes())
    assertFails {
      ScenarioPlan(
          "A",
          ScenarioTemplate.DUEL,
          30,
          30,
          listOf(StartingSide("Very long player name"), StartingSide("Side 2")),
        )
        .create()
    }
  }
}
