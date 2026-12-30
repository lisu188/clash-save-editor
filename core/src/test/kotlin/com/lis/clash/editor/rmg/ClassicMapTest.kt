package com.lis.clash.editor.rmg

import com.lis.clash.SaveFormat
import com.lis.clash.editor.*
import com.lis.clash.toIndex
import java.nio.file.Path
import kotlin.test.*
import org.junit.jupiter.api.io.TempDir

class ClassicMapTest {
  @Test
  fun originalSettingsSurviveEditsProjectsAndRecoveryWithoutChangingExports(@TempDir root: Path) {
    val plan =
      RandomMapPlan(
        4294967295,
        Layout.RING,
        4,
        3,
        Climate.ARID,
        Richness.RICH,
        Forces.FANTASY,
        Wardens.HEAVY,
        roads = false,
        towers = true,
        traps = true,
      )
    val code = "RMG1/4294967295/RING/4/3/ARID/RICH/FANTASY/HEAVY/-WT"
    assertEquals(code, plan.code())
    assertEquals(plan, RandomMapPlan.fromCode(code))
    for (bad in
      listOf(
        "",
        "RMG1",
        code + "/",
        code.dropLast(1),
        code.take(33),
        "RMG1/" + "a".repeat(1000),
        code.replace("RMG1", "RMG2"),
        code.replace("4294967295", "4294967296"),
        code.replace("-WT", "-XX"),
        code.replace("ARID", "INVALID"),
        code.replace("/4/", "/5/"),
        code.replace("RING", "RIVER_DUEL"),
        code.replace("/3/", "/6/"),
      )) assertNull(RandomMapPlan.fromCode(bad), bad)

    val document = plan.generate().create()
    document.undo()
    assertNull(document.randomMapPlan)
    document.redo()
    assertEquals(plan, document.randomMapPlan)
    document.execute(
      EditCommand.SetProperty(RecordId(RecordKind.BUILDING, 0), "storedMoney", "444"),
    )
    val dat = document.datBytes()
    val fac = document.facBytes()
    val file = root.resolve("map.clashproj")
    ProjectIO.save(document.detachedCopy(), file)
    val reopened = ProjectIO.load(file)
    assertFalse(reopened.dirty)
    assertEquals(plan, reopened.randomMapPlan)
    assertContentEquals(dat, reopened.datBytes())
    assertContentEquals(fac, reopened.facBytes())
    assertNull(SaveDocument.fromDat(dat, fac).randomMapPlan)

    val draft = ProjectDraft.newSession(root)
    assertTrue(draft.prepareWrite(document)())
    draft.close()
    val restored = ProjectDraft.restore(root, draft.id)
    restored.draft.use {
      assertEquals(plan, restored.document.randomMapPlan)
      assertContentEquals(dat, restored.document.datBytes())
      assertContentEquals(fac, restored.document.facBytes())
    }
  }

  @Test
  fun originalTurnAfterTheComputerDismantlesItsWatchtowers(@TempDir root: Path) {
    // Reproduce the two building losses from the original-game Wardens turn without a game file.
    val code = "RMG1/20261230/CROSSROADS/3/1/WOODED/NORMAL/FANTASY/MONSTERS/RW-"
    val generated = requireNotNull(RandomMapPlan.fromCode(code)).generate().create("Wardens")
    val dat = generated.datBytes()
    val base = requireNotNull(generated.facBytes())
    val lost = "(zginal-zamek 1 5)\r\n(zginal-zamek 2 6)\r\n"
    fun building(slot: Int) =
      SaveFormat.BUILDING_RECORDS_FILE_OFFSET + slot * SaveFormat.BUILDING_RECORD_SIZE
    for (slot in 5..6) dat.put(building(slot) + 16, 2, -1)
    dat.put(SaveFormat.GAME_TURN_COUNTER_FILE_OFFSET, 2, 2)
    val occupied = SaveFormat.OCCUPANCY_RECORDS_FILE_OFFSET + 2 * toIndex(67, 21)
    assertEquals(0x8005, dat.u16(occupied))
    val fac = base + lost.encodeToByteArray()
    val doc = SaveDocument.fromDat(dat, fac)
    assertEquals(emptyList(), doc.validate(true))
    assertEquals(18, doc.snapshot().entities.size)
    val path = root.resolve("0.dat")
    SaveSlotIO.export(doc, path)
    val copy = SaveSlotIO.load(path)
    assertContentEquals(dat, copy.datBytes())
    assertContentEquals(fac, copy.facBytes())

    // The marker is preserved. Neither the cell nor the record is free for new entities.
    assertFailsWith<IllegalArgumentException> { copy.execute(EditCommand.CreateArmy(67, 21, 0)) }
    val created = copy.execute(EditCommand.CreateBuilding(70, 83, 0, 0, "Post"))
    assertEquals(RecordId(RecordKind.BUILDING, 7), created)
    assertEquals(emptyList(), copy.validate(true))
    assertContentEquals(fac, copy.facBytes())
    copy.undo()
    assertContentEquals(dat, copy.datBytes())

    fun rejected(bytes: ByteArray = dat, events: String = lost) {
      val input = SaveDocument.fromDat(bytes, base + events.encodeToByteArray())
      assertTrue(input.validate(true).any { it.severity == IssueSeverity.ERROR })
      assertContentEquals(bytes, input.datBytes())
    }
    rejected(events = "")
    for (bad in listOf("0 5", "1 05", "1 100", "1 4", "1 5 6", "1 (5)", "1 5) (zginal-zamek 1 5")) {
      rejected(events = lost.replace("1 5", bad))
    }
    rejected(dat.copyOf().apply { put(occupied, 2, 65535) })
    rejected(dat.copyOf().apply { put(occupied + 2, 2, 0x8005) })
    rejected(dat.copyOf().apply { put(building(5) + 16, 2, 0) })
    rejected(dat.copyOf().apply { put(building(5) + 4, 1, 2) })
    rejected(dat.copyOf().apply { put(building(5), 1, 255) })
    rejected(dat.copyOf().apply { put(building(5) + 18, 2, 1) })
  }

  @Test
  fun presetsCreateEditableValidatedSavePairsWithOneHistoryStep() {
    val plans =
      listOf(
        RandomMapPlan(0),
        RandomMapPlan(
          4294967295L,
          Layout.RING,
          players = 5,
          humans = 5,
          climate = Climate.LAKELAND,
          traps = true,
        ),
        RandomMapPlan(21, players = 3, wardens = Wardens.MONSTERS, forces = Forces.FANTASY),
        RandomMapPlan(42, Layout.RIVER_DUEL, humans = 2, richness = Richness.RICH, traps = true),
        RandomMapPlan(
          9001,
          Layout.RING,
          players = 4,
          wardens = Wardens.LIGHT,
          climate = Climate.ARID,
          forces = Forces.MILITIA,
          richness = Richness.LEAN,
          roads = false,
          towers = false,
        ),
      )
    for (plan in plans) {
      assertEquals(plan, RandomMapPlan.fromCode(plan.code()))
      val scenario = plan.generate()
      val map = scenario.map
      val doc = scenario.create("Borderlands")
      assertTrue(doc.dirty)
      assertTrue(doc.validate(true).isEmpty(), plan.toString())
      val bytes = doc.datBytes()
      val facts = requireNotNull(doc.facBytes())
      assertEquals(SaveFormat.DAT_SIZE, bytes.size)
      val loaded = SaveDocument.fromDat(bytes, facts)
      assertEquals(emptyList(), loaded.validate(true))
      val snapshot = loaded.snapshot()
      val report = loaded.scenarioReport()
      assertEquals(100, snapshot.mapWidth)
      assertEquals(100, snapshot.mapHeight)
      assertEquals(plan.humans, snapshot.players.count { it.active && it.human })
      assertEquals(plan.players + (if (plan.guarded) 1 else 0), report.players.size)
      val sides = report.players.take(plan.players)
      assertTrue(
        sides.all {
          it.treasury == 250L &&
            it.population == 100 &&
            it.armies == 3 &&
            it.roster[17] == 1 &&
            it.buildings == (if (plan.towers) 2 else 1)
        },
      )
      assertEquals(1, sides.map { it.roster }.distinct().size)
      assertEquals(if (plan.towers) plan.players else 0, map.towers.size)
      assertEquals(if (plan.traps) plan.players else 0, map.traps.size)
      val trapMasks = map.traps.associate { it.at to (1 shl it.owner) }
      if (plan.guarded) {
        assertFalse(report.players.last().player.human)
        assertEquals(plan.players + 1, report.players.last().armies)
      }
      val forms = FacDocument.parse(facts).forms.map { it.atoms }
      for ((kind, points) in
        listOf("skarb" to map.treasures, "zamek_place" to map.sites, "swiatynia" to map.temples)) {
        assertEquals(
          points.map { listOf(kind, it.column.toString(), it.row.toString()) }.toSet(),
          forms.filter { it.first() == kind }.toSet(),
        )
      }
      assertEquals(map.starts.size, forms.count { it.first() == "zbudowano" })
      for (t in snapshot.tiles) {
        val at = Place(t.row, t.column)
        val i = at.index(map.size)
        assertEquals(map.terrain(i), t.terrain)
        assertEquals(map.overlay(i), t.overlay)
        assertEquals(map.road(i), t.road)
        assertEquals(trapMasks[at] ?: 0, t.trapMask)
      }
      for ((slot, army) in map.armies.withIndex()) {
        val entity = snapshot.entities.single { it.id == RecordId(RecordKind.ARMY, slot) }
        assertEquals(army.units, entity.units.map { it.type })
        assertEquals(army.owner, entity.owner)
        assertEquals(slot, snapshot.tiles[toIndex(army.at.row, army.at.column)].occupancy)
      }
      assertTrue(doc.undo())
      assertFalse(doc.canUndo)
      val fresh = SaveDocument.newScenario("Borderlands")
      assertContentEquals(fresh.datBytes(), doc.datBytes())
      assertContentEquals(fresh.facBytes(), doc.facBytes())
      assertTrue(doc.redo())
      assertContentEquals(bytes, doc.datBytes())
      assertContentEquals(facts, doc.facBytes())
    }
  }

  @Test
  fun seedsAreReplayableAndResourcesRespectTheirZones() {
    val plan = RandomMapPlan(13579, players = 4, wardens = Wardens.HEAVY)
    val a = plan.generate().create()
    val b = plan.generate().create()
    assertContentEquals(a.datBytes(), b.datBytes())
    assertContentEquals(a.facBytes(), b.facBytes())
    assertFalse(a.datBytes().contentEquals(plan.copy(seed = 13580).generate().create().datBytes()))
    val settings = buildList {
      for (layout in Layout.entries) for (climate in Climate.entries) for (richness in
        Richness.entries) {
        val n = if (layout == Layout.RIVER_DUEL) 2 else climate.ordinal + 2
        add(RandomMapPlan((size + 1L) * 79999, layout, n, climate = climate, richness = richness))
      }
    }
    for (setting in settings) {
      val scenario = setting.generate()
      val map = scenario.map
      assertTrue(map.roadCells > 0)
      val network = BooleanArray(10000) { map.road(it) != 65535 }
      assertEquals(map.roadCells, reached(network, 100, network.indexOf(true)).count { it })
      assertEquals(setting.players, scenario.zones.count { it.kind == ZoneKind.HOME })
      for ((id, zone) in scenario.zones.withIndex()) {
        fun inside(p: Place) = scenario.zoneAt(p.index(100)) == id
        val rewards = map.treasures.filter(::inside)
        assertTrue(rewards.any { it.distance(zone.at) <= 8 })
        assertEquals(1, map.temples.count(::inside))
        if (zone.kind == ZoneKind.HOME) assertEquals(setting.richness.caches, rewards.size)
        if (zone.kind == ZoneKind.FRONTIER) assertTrue(rewards.size > setting.richness.caches)
        val entrances =
          listOf(
            zone.at.shift(-2, 0),
            zone.at.shift(0, 3),
            zone.at.shift(3, 0),
            zone.at.shift(0, -2),
            zone.at.shift(-2, 1),
            zone.at.shift(1, 3),
            zone.at.shift(3, 1),
            zone.at.shift(1, -2),
          )
        assertTrue(entrances.any { network[it.index(100)] }, "$setting, $zone")
      }
      assertTrue(
        map.temples.all { map.overlay(it.index(100)) in setOf(728, 730, 732, 734, 736, 738) },
      )
      assertEquals(map.sites.size * 4, map.cells.count { map.terrain(it) in 707..714 })
      if (setting.mirrored) {
        assertEquals(2, map.bridgeCount)
        for (i in map.cells) assertEquals(map.travelCost(i), map.travelCost(9999 - i))
        for (site in map.sites) assertTrue(site.opposite(100, 2) in map.sites)
        for (p in map.treasures) assertTrue(p.opposite(100) in map.treasures)
      }
    }
  }

  @Test
  fun impossiblePlayerAndTargetCombinationsFailBeforeEditing() {
    val p = RandomMapPlan(42)
    for (bad in
      listOf(
        p.copy(seed = -1),
        p.copy(seed = 4294967296),
        p.copy(players = 1),
        p.copy(players = 6),
        p.copy(humans = 0),
        p.copy(humans = 3),
        p.copy(players = 5, wardens = Wardens.HEAVY),
        p.copy(layout = Layout.RIVER_DUEL, players = 3),
        p.copy(layout = Layout.RIVER_DUEL, roads = false),
        p.copy(layout = Layout.RIVER_DUEL, wardens = Wardens.LIGHT),
      )) {
      assertFailsWith<IllegalArgumentException> { bad.generate() }
    }
    val scenario = p.generate()
    assertFailsWith<IllegalArgumentException> { scenario.create(" ") }
    assertFailsWith<IllegalArgumentException> { scenario.create("sixteenLetters!!") }
    assertFailsWith<IllegalArgumentException> {
      SaveDocument.newScenario().execute(EditCommand.PaintTiles(listOf(0), terrain = 595))
    }
  }
}
