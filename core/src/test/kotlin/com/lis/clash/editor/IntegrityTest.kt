package com.lis.clash.editor

import com.lis.clash.SaveFormat as F
import kotlin.test.*

class IntegrityTest {
  @Test
  fun reportTotalsUseUnsignedTreasuryAndSeparateCargoFromFieldStrength() {
    val doc = scenario()
    val army = RecordId(RecordKind.ARMY, 0)
    val castle = RecordId(RecordKind.BUILDING, 0)
    doc.execute(EditCommand.AddUnit(army, 31))
    doc.execute(
      EditCommand.SetProperty(RecordId(RecordKind.ARMY_UNIT, 0, 1), "currentHealthPercent", "255"),
    )
    doc.execute(EditCommand.AddUnit(castle, 9))
    doc.execute(EditCommand.AddUnit(castle, 9))
    doc.execute(EditCommand.SetProperty(castle, "storedMoney", "4294967295"))
    val before = doc.datBytes()
    val revision = doc.revision
    val report = doc.scenarioReport()
    assertEquals(2, report.players.size)
    assertEquals(255, report.players[0].carriedGold)
    assertEquals(1, report.players[0].troops)
    assertEquals(2, report.players[1].garrison)
    assertEquals(mapOf(9 to 2), report.players[1].roster)
    assertEquals(4294967295L, report.players[1].treasury)
    assertEquals(0, report.errors)
    assertEquals(2, report.factCounts?.get("gameinfo"))
    assertTrue("4294967295" in report.text())
    assertEquals(revision, doc.revision)
    assertContentEquals(before, doc.datBytes())
  }

  private fun scenario(): SaveDocument =
    SaveDocument.newScenario().apply {
      execute(EditCommand.ConfigurePlayer(0, true, true))
      execute(EditCommand.ConfigurePlayer(1, true, false))
      execute(EditCommand.CreateArmy(45, 30, 0))
      execute(EditCommand.CreateBuilding(11, 11, 1))
    }

  @Test
  fun invalidDimensionsCannotIndexOutsidePhysicalStorage() {
    val source = scenario()
    val dat = source.datBytes()
    dat[F.MAP_WIDTH_FILE_OFFSET] = 120
    dat[F.ARMY_RECORDS_FILE_OFFSET] = 110
    val doc = SaveDocument.fromDat(dat, source.facBytes())
    assertTrue(doc.snapshot().issues.any { it.recordId == RecordId(RecordKind.ARMY, 0) })
  }

  @Test
  fun occupancyTerrainOwnerAndBuildingDiagnosticsNameTheExactRecord() {
    val source = scenario()
    val dat = source.datBytes()
    dat[F.OCCUPANCY_RECORDS_FILE_OFFSET + 2 * 4530] = (-1).toByte()
    dat[F.TILE_RECORDS_FILE_OFFSET + 14 * 4310 + 1] = 64
    dat[F.ARMY_RECORDS_FILE_OFFSET + 8] = 1
    dat[F.ARMY_RECORDS_FILE_OFFSET + 316] = 101
    dat[F.BUILDING_RECORDS_FILE_OFFSET + 4] = 17
    val doc = SaveDocument.fromDat(dat, source.facBytes())
    val issues = doc.validate(true)
    assertTrue(
      issues.any {
        it.recordId == RecordId(RecordKind.TILE, 4530) && it.message.contains("Occupancy")
      },
    )
    assertTrue(
      issues.any {
        it.recordId == RecordId(RecordKind.TILE, 4310) && it.message.contains("terrain")
      },
    )
    assertTrue(
      issues.any {
        it.recordId == RecordId(RecordKind.ARMY_UNIT, 0, 0) && it.message.contains("owner")
      },
    )
    assertTrue(
      issues.any { it.recordId == RecordId(RecordKind.ARMY, 0) && it.message.contains("waypoint") },
    )
    assertTrue(
      issues.any { it.recordId == RecordId(RecordKind.BUILDING, 0) && it.message.contains("type") },
    )
    assertContentEquals(dat, doc.datBytes())
  }

  @Test
  fun invalidFactsReturnPlacementErrorsWithoutBreakingHover() {
    val source = scenario()
    val doc = SaveDocument.fromDat(source.datBytes(), "malformed".toByteArray())
    assertNotNull(
      doc.placementProblem(listOf(EditCommand.Move(RecordId(RecordKind.ARMY, 0), 3, 3))),
    )
    assertEquals(0, doc.revision)
  }
}
