package com.lis.clash.editor.rmg

import com.lis.clash.editor.SaveDocument
import com.lis.clash.editor.StartingSide

enum class Layout {
  CROSSROADS,
  RING,
  RIVER_DUEL,
}

enum class Climate(val desert: Int, val forest: Int, val lakes: Int, val marshes: Int) {
  TEMPERATE(19, 24, 3, 3),
  WOODED(9, 46, 2, 2),
  ARID(58, 14, 1, 1),
  LAKELAND(12, 21, 6, 5),
}

enum class Richness(val caches: Int) {
  LEAN(2),
  NORMAL(4),
  RICH(7),
}

enum class Forces(val vanguard: List<Int>, val scouts: List<Int>, val garrison: List<Int>) {
  MILITIA(listOf(1, 1, 9), listOf(15), listOf(0, 3)),
  REGULAR(listOf(2, 3, 1, 9, 15), listOf(5, 5), listOf(1, 9, 0)),
  FANTASY(listOf(16, 21, 23, 24), listOf(19, 15), listOf(3, 10, 16)),
}

/** Extra guards belong to a real computer side. There is no spare neutral owner in the DAT. */
enum class Wardens(val patrol: List<Int>) {
  NONE(emptyList()),
  LIGHT(listOf(1, 9)),
  HEAVY(listOf(4, 4, 10, 7)),
  MONSTERS(listOf(20, 21, 22, 23, 24)),
}

data class RandomMapPlan(
  val seed: Long,
  val layout: Layout = Layout.CROSSROADS,
  val players: Int = 2,
  val humans: Int = 1,
  val climate: Climate = Climate.TEMPERATE,
  val richness: Richness = Richness.NORMAL,
  val forces: Forces = Forces.REGULAR,
  val wardens: Wardens = Wardens.NONE,
  val roads: Boolean = true,
  val towers: Boolean = true,
  val traps: Boolean = false,
) {
  val guarded
    get() = wardens != Wardens.NONE

  val mirrored
    get() = layout == Layout.RIVER_DUEL

  private fun validate() {
    require(seed in 0..0xffffffffL) { "Seed must be between 0 and 4294967295" }
    require(players in 2..5 && humans in 1..players) { "Choose 2–5 players and at least one human" }
    require(!guarded || players < 5) { "The Wardens need one computer slot" }
    require(!mirrored || players == 2 && !guarded && roads) {
      "River duel needs two players, bridges and no extra faction"
    }
  }

  /** Stable ASCII settings for the clipboard and optional project metadata. */
  fun code(): String {
    validate()
    val flags = (if (roads) "R" else "-") + (if (towers) "W" else "-") + (if (traps) "T" else "-")
    return "RMG1/$seed/$layout/$players/$humans/$climate/$richness/$forces/$wardens/$flags"
  }

  companion object {
    /** Parsing never generates a map or touches the embedded DAT and FAC. */
    fun fromCode(code: String): RandomMapPlan? {
      if (code.length > 128 || !code.startsWith("RMG1/")) return null
      val fields = code.split('/')
      if (fields.size != 10 || fields[9].length != 3) return null
      return try {
        val plan =
          RandomMapPlan(
            seed = fields[1].toLong(),
            layout = Layout.valueOf(fields[2]),
            players = fields[3].toInt(),
            humans = fields[4].toInt(),
            climate = Climate.valueOf(fields[5]),
            richness = Richness.valueOf(fields[6]),
            forces = Forces.valueOf(fields[7]),
            wardens = Wardens.valueOf(fields[8]),
            roads = fields[9][0] == 'R',
            towers = fields[9][1] == 'W',
            traps = fields[9][2] == 'T',
          )
        plan.takeIf { it.code() == code }
      } catch (_: IllegalArgumentException) {
        null
      }
    }
  }

  fun generate(): ClassicMap {
    validate()
    val rng = SeedStream(seed)
    repeat(40) {
      try {
        return draw(Landscape(100, rng, mirrored))
      } catch (_: Redraw) {
        // Discard the whole draw if a road, reward, bridge or wide approach would not fit.
      }
    }
    throw IllegalArgumentException("No balanced landscape fits this seed")
  }

  private fun draw(world: Landscape): ClassicMap {
    val graph = ZoneGraph.build(this, world.rng)
    val roster = Roster()
    world.desert(climate.desert, 25 to 3, 10 to 2, 5 to 1)
    for (zone in graph.zones) {
      if (zone.kind == ZoneKind.HOME || zone.kind == ZoneKind.CENTER && guarded) {
        roster.settle(world, zone)
      } else {
        world.sites.add(zone.at)
        world.foundation(zone.at)
        if (guarded && zone.kind == ZoneKind.FRONTIER) {
          val at = zone.at.shift(2, 1)
          world.zone(zone.at, 2, 4, GRASS)
          roster.groups.add(FieldGroup(at, players, wardens.patrol))
        }
      }
    }
    with(world) {
      if (mirrored) river(graph.turned)
      val factor = if (mirrored) 2 else 1
      patches(WATER, (climate.lakes + factor - 1) / factor, 3, 4)
      patches(SWAMP, (climate.marshes + factor - 1) / factor, 3, 3)
      mountains(9 / factor)
      hills(10 / factor)
      mend()
      tiles()
      if (this@RandomMapPlan.roads) graph.pave(this)
      val regions = graph.populate(this, richness)
      plant(climate.forest, scatterTreasures = false)
      val map = GeneratedMap(seed, this, roster.starts, roster.groups, roster.towers, roster.traps)
      if (mirrored) map.checkSymmetryAndAccess()
      return ClassicMap(this@RandomMapPlan, map, graph.zones, regions)
    }
  }

  private inner class Roster {
    val starts = mutableListOf<StartCastle>()
    val groups = mutableListOf<FieldGroup>()
    val towers = mutableListOf<OwnedSite>()
    val traps = mutableListOf<OwnedSite>()

    fun settle(world: Landscape, zone: MapZone) {
      val owner = starts.size
      val at = zone.at
      val reverse = mirrored && owner == 1
      fun offset(dy: Int, dx: Int) = if (reverse) at.shift(1 - dy, 1 - dx) else at.shift(dy, dx)
      world.zone(at, 5, 7, GRASS)
      world.yard(world.clear, at)
      world.yard(world.bare, at, 4, 5)
      if (zone.kind == ZoneKind.CENTER) {
        check(owner == players)
        starts.add(
          StartCastle(at, StartingSide("Wardens", human = false, treasury = 250), wardens.patrol),
        )
        groups.add(FieldGroup(offset(2, 1), owner, wardens.patrol))
        return
      }
      check(zone.player == owner)
      val name = listOf("Red", "Blue", "Gold", "Violet", "Green")[owner]
      val player =
        StartingSide(
          name,
          human = owner < humans,
          unitType = forces.vanguard.first(),
          treasury = 250,
        )
      starts.add(StartCastle(at, player, forces.garrison))
      groups.add(FieldGroup(offset(2, 1), owner, forces.vanguard))
      groups.add(FieldGroup(offset(2, 0), owner, listOf(17, 9)))
      groups.add(FieldGroup(offset(-1, 2), owner, forces.scouts))
      if (this@RandomMapPlan.towers) {
        val spot = offset(0, 4)
        world.yard(world.clear, spot, 0, 0)
        towers.add(OwnedSite(spot, owner))
      }
      if (this@RandomMapPlan.traps) {
        val spot = offset(3, 3)
        world.yard(world.clear, spot, 0, 0)
        traps.add(OwnedSite(spot, owner))
      }
    }
  }
}

class ClassicMap
internal constructor(
  val plan: RandomMapPlan,
  val map: GeneratedMap,
  val zones: List<MapZone>,
  private val regions: IntArray,
) {
  fun zoneAt(cell: Int): Int = regions[cell]

  fun create(name: String = "Map ${map.seed}"): SaveDocument =
    SaveDocument.newRandomScenario(name, this)
}
