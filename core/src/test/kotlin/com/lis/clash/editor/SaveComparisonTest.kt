package com.lis.clash.editor

import com.lis.clash.SaveFormat as F
import kotlin.test.*

class SaveComparisonTest {
  @Test
  fun staleWaypointBytesAreVisibleButDoNotCountAsChangedMovementOrders() {
    val original = SaveDocument.newScenario()
    original.execute(EditCommand.ConfigurePlayer(0, true, true))
    original.execute(EditCommand.CreateArmy(4, 4, 0))
    val b = original.datBytes()
    b[F.ARMY_RECORDS_FILE_OFFSET + 320] = 4
    b[F.ARMY_RECORDS_FILE_OFFSET + 321] = 3
    val diff = compareSaves(original, SaveDocument.fromDat(b, original.facBytes()))
    assertEquals(2, diff.changedBytes)
    assertTrue(diff.orders.isEmpty())
    assertEquals("Unused waypoint bytes", diff.records.single().fields.single().label)
  }

  @Test
  fun everyPhysicalByteIsAssignedExactlyOnceIncludingInactiveSlotsAndUnresolvedFields() {
    val before = SaveDocument.newScenario()
    val from = before.datBytes()
    val after =
      SaveDocument.fromDat(
        ByteArray(from.size) { from[it].toInt().inv().toByte() },
        before.facBytes(),
      )
    val change = compareSaves(before, after)
    assertEquals(from.size, change.changedBytes)
    val cover = IntArray(from.size)
    for (record in change.records) for (field in record.fields) {
      for (i in field.offset until field.offset + field.length) cover[i]++
    }
    assertTrue(cover.all { it == 1 })
    assertEquals(10000, change.records.count { it.id.kind == RecordKind.TILE })
    assertEquals(5000, change.records.count { it.id.kind == RecordKind.ARMY_UNIT })
    assertEquals(1200, change.records.count { it.id.kind == RecordKind.BUILDING_UNIT })
    assertEquals(500, change.orders.size)
    assertTrue(change.unresolved > 0)
    assertFalse(change.companionChanged)
  }

  @Test
  fun changesToAUnitTreasuryTerrainAndPathRemainDistinctAndReadOnly() {
    val draft = SaveDocument.newScenario()
    draft.execute(EditCommand.ConfigurePlayer(0, true, true, name = "A"))
    val army = draft.execute(EditCommand.CreateArmy(5, 5, 0))!!
    val castle = draft.execute(EditCommand.CreateBuilding(2, 2, 0))!!
    val bytes = draft.datBytes()
    val order = F.ARMY_RECORDS_FILE_OFFSET + 316
    bytes[order] = 1
    bytes[order + 4] = 7
    bytes[order + 5] = 3
    bytes[order + 6] = 43
    val before = SaveDocument.fromDat(bytes, draft.facBytes())
    val after = before.detachedCopy()
    val unit = RecordId(RecordKind.ARMY_UNIT, 0, 0)
    after.execute(EditCommand.SetProperty(unit, "morale", "15"))
    after.execute(EditCommand.SetProperty(castle, "storedMoney", "4294967295"))
    after.execute(EditCommand.PaintTiles(listOf(384), overlay = 728))
    after.execute(EditCommand.Move(army, 7, 5))
    val original = after.datBytes()
    val revision = after.revision
    val comparison = compareSaves(before, after)
    assertEquals(army, comparison.orders.single().id)
    assertTrue(comparison.report().contains("1 waypoint(s) to 3,7 · cost 43 → None"))
    assertTrue(comparison.report().contains("Treasury · 200 → 4294967295"))
    assertEquals("15", comparison.records.single { it.id == unit }.fields.single().after)
    assertTrue(comparison.records.any { it.id == RecordId(RecordKind.TILE, 384) })
    assertEquals(1, comparison.facts!!.single { it.name == "swiatynia" }.added)
    assertEquals(bytes.indices.count { bytes[it] != original[it] }, comparison.changedBytes)
    assertContentEquals(original, after.datBytes())
    assertEquals(revision, after.revision)
    assertEquals(0, before.revision)
    repeat(4) { after.undo() }
    assertTrue(compareSaves(before, after).identical)
  }

  @Test
  fun originalSaveAddsOneCarriageReturnPerFactWithoutChangingItsArguments() {
    val dat = SaveDocument.newScenario().datBytes()
    val lf = (0 until 12).joinToString("") { "(pulapka 22 $it)\n" }
    val crlf = lf.replace("\n", "\r\n")
    fun read(text: String) = SaveDocument.fromDat(dat, text.toByteArray())
    val expected = "Only FAC line endings changed"
    for ((a, b) in listOf(lf to crlf, crlf to lf)) {
      val before = read(a)
      val after = read(b)
      val change = compareSaves(before, after)
      assertTrue(expected in change.report())
      assertTrue(change.companionChanged)
      assertFalse(change.identical)
      assertEquals(0, change.changedBytes)
      assertTrue(change.facts!!.isEmpty())
      assertContentEquals(b.toByteArray(), after.facBytes())
    }
    for (other in
      listOf(
        lf,
        lf.trimEnd(),
        lf.replace("22", "23"),
        crlf.replace(" ", "  "),
        lf.replace("\n", "\r"),
      )) {
      assertFalse(expected in compareSaves(read(lf), read(other)).report())
    }
  }

  @Test
  fun differentFacEncodingsAndOpaqueBytesAreVisibleWithoutGuessing() {
    val b = SaveDocument.newScenario().datBytes()
    val one = SaveDocument.fromDat(b)
    val other = SaveDocument.fromDat(b, byteArrayOf(), "windows-1252")
    val result = compareSaves(one, other)
    assertTrue(result.companionChanged)
    assertFalse(result.identical)
    assertEquals(0, result.changedBytes)
    b[16 + 14 * 502 + 6] = 12
    val malformed = SaveDocument.fromDat(b, "not-facts".toByteArray())
    val changes = compareSaves(one, malformed)
    assertNull(changes.facts)
    assertTrue(changes.records.single().fields.single().unresolved)
    assertEquals(1, changes.changedBytes)
    assertEquals(502, changes.records.single().id.slot)
  }
}
