package com.lis.clash.editor.rmg

import com.lis.clash.SaveFormat
import com.lis.clash.editor.*
import com.lis.clash.toIndex
import kotlin.test.*

class ClassicMapTest {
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
