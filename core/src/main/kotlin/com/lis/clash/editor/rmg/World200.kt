// World200 v4 compatibility. Derived from the original map generator in lisu188/clash-hd.
// Copyright (c) 2026 Andrzej Lis. MIT, see META-INF/clash-hd-LICENSE.txt.
package com.lis.clash.editor.rmg

import com.lis.clash.editor.StartingSide
import kotlin.math.abs

/**
 * The HD launcher takes an unsigned seed, not a DAT. Its revision fixes the entire skirmish,
 * including the forces and sequence of random draws. Keep this entry point isolated from presets.
 */
class World200 private constructor(val map: GeneratedMap) {
  companion object {
    const val REVISION = "world200_generator_v4"
    const val SIZE = 200

    fun generate(seed: Long): World200 {
      val rng = SeedStream(seed xor 0x5B1D7C43L)
      repeat(40) {
        try {
          return World200(draw(seed, Landscape(SIZE, rng, mirrored = true)))
        } catch (_: Redraw) {
          // A failed attempt consumes its own random numbers, as it does in the launcher.
        }
      }
      throw IllegalArgumentException("No balanced landscape fits this seed")
    }

    private fun draw(seed: Long, landscape: Landscape): GeneratedMap =
      with(landscape) {
        val turned = rng.below(2) != 0
        val close = 48 + rng.below(13)
        val wide = 66 + rng.below(23)
        val start = if (turned) Place(close, wide) else Place(wide, close)
        settle(start, turned)
        desert(17, 40 to 3, 20 to 2, 10 to 1)
        zone(start, 5, 7, GRASS)
        yard(clear, start)
        yard(clear, start.shift(3, 1), 0, 0)
        yard(bare, start, 2, 4)
        for (i in sites.indices step 2) foundation(sites[i])
        river(turned)
        patches(WATER, 4, 5, 5)
        patches(SWAMP, 7, 4, 5)
        mountains(20)
        hills(15)
        mend()
        tiles()
        RoadNetwork(this).apply {
          hdCrossing(start)
          finish()
        }
        plant()
        val players =
          listOf("Red", "Computer").mapIndexed { owner, name ->
            val side = StartingSide(name, human = owner == 0, unitType = 5, treasury = 250)
            StartCastle(if (owner == 0) start else start.opposite(SIZE, 2), side, listOf(17, 0))
          }
        val groups =
          listOf(
            FieldGroup(start.shift(2, 0), 0, listOf(5)),
            FieldGroup(start.shift(2, 1), 0, listOf(1, 9, 1, 15)),
            FieldGroup(start.shift(3, 1), 0, listOf(17, 9)),
            FieldGroup(start.shift(-1, 2), 0, listOf(16, 16, 1, 1, 1, 1, 1, 1)),
          )
        val forces = groups + groups.map { it.copy(at = it.at.opposite(SIZE), owner = 1) }
        GeneratedMap(seed, this, players, forces).also { it.checkSymmetryAndAccess() }
      }

    private fun Landscape.settle(start: Place, turned: Boolean) {
      val taken = mutableListOf(start, start.opposite(size, 2))
      repeat(6000) { attempt ->
        if (sites.size == 12) return
        val candidate: Place
        val distance: Int
        if (sites.isEmpty()) {
          val reach = 21 + rng.below(6)
          val along = rng.below(2 * reach + 1) - reach
          candidate =
            when (rng.below(4)) {
              0 -> start.shift(-reach, along)
              1 -> start.shift(reach, along)
              2 -> start.shift(along, -reach)
              else -> start.shift(along, reach)
            }
          distance = 21
        } else {
          candidate = Place(10 + rng.below(179), 10 + rng.below(179))
          distance = maxOf(20, 34 - attempt / 60)
        }
        val across = if (turned) candidate.row else candidate.column
        if (candidate.row !in 10..188 || candidate.column !in 10..188 || abs(across - 99) < 13)
          return@repeat
        val pair = listOf(candidate, candidate.opposite(size, 2))
        if (pair.all { a -> taken.all { b -> a.distance(b) >= distance } }) {
          sites.addAll(pair)
          taken.addAll(pair)
        }
      }
      throw Redraw()
    }
  }
}

/** Artwork is directional. Compare movement costs and require wide approaches without bridges. */
internal fun GeneratedMap.checkSymmetryAndAccess() {
  val width = size
  val land = BooleanArray(size * size)
  for (i in cells) {
    check(travelCost(i) == travelCost(cells.last - i))
    land[i] = travelCost(i) > 0 && road(i) !in 877..882
  }
  val wide = BooleanArray(land.size)
  for (i in size until land.size - size) {
    if (i % width == 0 || i % width == width - 1) continue
    wide[i] = (i - size..i + size step size).all { land[it - 1] && land[it] && land[it + 1] }
  }
  val seen = reached(wide, size, starts.first().at.shift(-2, 0).index(size))
  for (at in starts.map { it.at } + sites) {
    for (dy in intArrayOf(-2, 3)) for (dx in intArrayOf(-2, 3)) {
      if (!seen[at.shift(dy, dx).index(size)]) throw Redraw()
    }
  }
}
