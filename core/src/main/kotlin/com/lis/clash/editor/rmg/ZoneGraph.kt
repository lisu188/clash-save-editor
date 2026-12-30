package com.lis.clash.editor.rmg

import kotlin.math.roundToInt

enum class ZoneKind {
  HOME,
  EXPANSION,
  FRONTIER,
  CENTER,
}

data class MapZone(val kind: ZoneKind, val at: Place, val player: Int? = null)

/** A template describes which regions should meet. Terrain determines the actual paths. */
internal class ZoneGraph
private constructor(
  val zones: List<MapZone>,
  private val paths: List<Pair<MapZone, MapZone>>,
  val turned: Boolean = false,
) {
  companion object {
    fun build(plan: RandomMapPlan, rng: SeedStream): ZoneGraph {
      if (plan.mirrored) return riverDuel(rng)
      val n = plan.players
      val angle = rng.below(360)
      fun radial(turn: Double, radius: Int): Place {
        val theta = (angle + 360.0 * turn / n) * StrictMath.PI / 180
        return Place(
          49 + (radius * StrictMath.sin(theta)).roundToInt(),
          49 + (radius * StrictMath.cos(theta)).roundToInt(),
        )
      }
      val homes = List(n) { i -> MapZone(ZoneKind.HOME, radial(i.toDouble(), 37), i) }
      val expansions =
        List(n) { i ->
          MapZone(ZoneKind.EXPANSION, radial(i + (rng.below(9) - 4) / 100.0, 23), i)
        }
      val frontier =
        List(n) { i ->
          MapZone(
            ZoneKind.FRONTIER,
            radial(i + 0.5 + (rng.below(13) - 6) / 100.0, 30 + rng.below(6)),
          )
        }
      val center = MapZone(ZoneKind.CENTER, Place(47 + rng.below(5), 47 + rng.below(5)))
      val paths = mutableListOf<Pair<MapZone, MapZone>>()
      for (i in 0 until n) {
        paths.add(homes[i] to expansions[i])
        if (plan.layout == Layout.CROSSROADS) {
          paths.add(expansions[i] to center)
          paths.add(frontier[i] to center)
        } else {
          paths.add(expansions[i] to frontier[i])
          paths.add(frontier[i] to expansions[(i + 1) % n])
        }
      }
      if (plan.layout == Layout.RING && plan.guarded) paths.add(center to frontier[rng.below(n)])
      val hubs =
        if (plan.layout == Layout.CROSSROADS || plan.guarded) listOf(center) else emptyList()
      return ZoneGraph(homes + expansions + frontier + hubs, paths)
    }

    private fun riverDuel(rng: SeedStream): ZoneGraph {
      val turned = rng.below(2) != 0
      val zones = mutableListOf<MapZone>()
      fun pair(kind: ZoneKind, along: Int, across: Int) {
        val first = if (turned) Place(across, along) else Place(along, across)
        zones += MapZone(kind, first, if (kind == ZoneKind.FRONTIER) null else 0)
        zones += MapZone(kind, first.opposite(100, 2), if (kind == ZoneKind.FRONTIER) null else 1)
      }
      val y = 16 + rng.below(9)
      val x = 16 + rng.below(8)
      pair(ZoneKind.HOME, y, x)
      pair(ZoneKind.EXPANSION, y + 14, x + 2 + rng.below(6))
      pair(ZoneKind.FRONTIER, 53 + rng.below(6), 25 + rng.below(6))
      pair(ZoneKind.FRONTIER, 75 + rng.below(9), 15 + rng.below(10))
      return ZoneGraph(zones, emptyList(), turned)
    }
  }

  fun pave(world: Landscape) {
    val network = RoadNetwork(world)
    if (world.mirrored) network.hdCrossing(zones.first().at)
    else for ((from, to) in paths) network.connect(from.at, to.at)
    network.finish()
  }

  /** Warped Voronoi regions provide each zone with an independent budget and placement pool. */
  fun populate(world: Landscape, richness: Richness): IntArray =
    with(world) {
      val regions = IntArray(terrain.size)
      val candidates = List(zones.size) { mutableListOf<Int>() }
      val horizontal = noise(10 to 2, 5 to 1)
      val vertical = noise(10 to 2, 5 to 1)
      val end = if (mirrored) terrain.size / 2 else terrain.size
      for (i in 0 until end) {
        val k = i + i / size
        val y = i / size
        val x = i % size
        val row = y * 32 + vertical[k] - 128
        val column = x * 32 + horizontal[k] - 128
        var best = Int.MAX_VALUE
        var zoneId = 0
        for ((id, zone) in zones.withIndex()) {
          val dy = row - 32 * zone.at.row - 16
          val dx = column - 32 * zone.at.column - 16
          val distance = dy * dy + dx * dx
          if (distance < best) {
            best = distance
            zoneId = id
          }
        }
        regions[i] = zoneId
        if (mirrored) regions[regions.lastIndex - i] = zoneId xor 1
      }
      for (i in terrain.indices) {
        val id = regions[i]
        if (mirrored && id % 2 == 1) continue
        if (i / size !in 3 until size - 3 || i % size !in 3 until size - 3) continue
        if (
          bare[i] ||
            clear[i] ||
            links[i] != 0 ||
            overlay[i] != EMPTY ||
            rock[i + size] ||
            rock[i - size]
        )
          continue
        if (terrain[i] == 0 || terrain[i] == 4) candidates[id].add(i)
      }

      val used = BooleanArray(terrain.size)
      for ((id, zone) in zones.withIndex()) {
        if (mirrored && id % 2 == 1) continue
        val pool = candidates[id]
        fun place(shrine: Int? = null, nearby: Boolean = false) {
          // Keep rewards spaced even on a rich map, relaxing the gap only in small regions.
          for (gap in 3 downTo 1) {
            val choices = pool.filter { i ->
              // Check both corners of the 2 × 2 anchor. A half-turn exchanges them.
              (!nearby ||
                (i / size - zone.at.row in -7..8 && i % size - zone.at.column in -7..8)) &&
                (-gap..gap).none { dy -> (-gap..gap).any { dx -> used[i + dy * size + dx] } }
            }
            if (choices.isEmpty()) continue
            val i = choices[rng.below(choices.size)]
            paired(i, terrain.lastIndex) { k ->
              if (shrine != null) overlay[k] = shrine
              else terrain[k] = if (terrain[k] == 4) 755 else 752
              used[k] = true
              bare[k] = true
            }
            return
          }
          throw Redraw()
        }

        val budget =
          when (zone.kind) {
            ZoneKind.HOME -> richness.caches
            ZoneKind.EXPANSION -> richness.caches - 1
            ZoneKind.FRONTIER -> richness.caches + 2
            ZoneKind.CENTER -> richness.caches + 4
          }
        place(nearby = true)
        // The alternating IDs in each three-pair family are already visited.
        val base =
          if (zone.kind == ZoneKind.EXPANSION || zone.kind == ZoneKind.FRONTIER) 734 else 728
        place(base + 2 * rng.below(3))
        repeat(budget - 1) { place() }
      }
      regions
    }
}
