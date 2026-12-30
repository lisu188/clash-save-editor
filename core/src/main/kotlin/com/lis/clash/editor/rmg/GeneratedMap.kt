// World200 v4 compatibility. Derived from the original map generator in lisu188/clash-hd.
// Copyright (c) 2026 Andrzej Lis. MIT, see META-INF/clash-hd-LICENSE.txt.
package com.lis.clash.editor.rmg

import com.lis.clash.editor.StartingSide
import kotlin.math.abs
import kotlin.math.max

/** Screen coordinates. Neither a DAT slot nor a native MAP offset. */
data class Place(val row: Int, val column: Int) {
  fun index(side: Int): Int {
    require(row in 0 until side && column in 0 until side)
    return row * side + column
  }

  internal fun opposite(side: Int, extent: Int = 1) =
    Place(side - extent - row, side - extent - column)

  internal fun shift(dy: Int, dx: Int) = Place(row + dy, column + dx)

  internal fun distance(to: Place) = max(abs(row - to.row), abs(column - to.column))
}

data class StartCastle(val at: Place, val player: StartingSide, val garrison: List<Int>)

data class FieldGroup(val at: Place, val owner: Int, val units: List<Int>)

data class OwnedSite(val at: Place, val owner: Int)

/** A complete, checked map. Layer indices are row * size + column for both output targets. */
class GeneratedMap
internal constructor(
  val seed: Long,
  landscape: Landscape,
  val starts: List<StartCastle>,
  val armies: List<FieldGroup>,
  val towers: List<OwnedSite> = emptyList(),
  val traps: List<OwnedSite> = emptyList(),
) {
  val size = landscape.size
  private val tiles = landscape.terrain
  private val covers = landscape.overlay
  private val routes = landscape.roads
  val cells = tiles.indices
  val sites = landscape.sites.sortedBy { it.index(size) }
  val treasures = positions { tiles[it] == 752 || tiles[it] == 755 }
  val temples = positions { covers[it] in 728..739 }
  val bridgeCount = routes.count { it == 877 || it == 880 }
  val roadCells = routes.count { it != EMPTY }
  val connectedLandCells: Int

  fun terrain(cell: Int) = tiles[cell]

  fun overlay(cell: Int) = covers[cell]

  fun road(cell: Int) = routes[cell]

  fun travelCost(cell: Int): Int = if (routes[cell] != EMPTY) 3 else TileSet.cost(tiles[cell])

  private fun positions(matches: (Int) -> Boolean) =
    cells.filter(matches).map { Place(it / size, it % size) }

  init {
    check(starts.size in 2..5 && starts.any { it.player.human })
    val occupied = BooleanArray(cells.count())
    val land = BooleanArray(tiles.size) { travelCost(it) > 0 }
    fun reserve(i: Int) {
      check(!occupied[i] && land[i] && covers[i] == EMPTY && routes[i] == EMPTY)
      occupied[i] = true
    }
    starts.forEach { castle ->
      val i = castle.at.index(size)
      for (k in block(i, size)) {
        reserve(k)
        check(tiles[k] == 0)
        land[k] = false
      }
    }
    fun reserveSite(site: OwnedSite): Int {
      val i = site.at.index(size)
      check(site.owner in starts.indices && tiles[i] == 0)
      reserve(i)
      return i
    }
    towers.forEach { land[reserveSite(it)] = false }
    traps.forEach { reserveSite(it) }
    armies.forEach { group ->
      check(group.owner in starts.indices && group.units.size in 1..10)
      val i = group.at.index(size)
      reserve(i)
      check(tiles[i] == 0)
    }
    check(tiles.count { it in 707..714 } == 4 * sites.size)
    sites.forEach { place ->
      val i = place.index(size)
      check(tiles[i] == 707 || tiles[i] == 711)
      block(i, size).forEachIndexed { part, k ->
        reserve(k)
        check(tiles[k] == tiles[i] + part)
      }
    }
    treasures.forEach {
      val i = it.index(size)
      // V4 can put a diggable tile under the overhang of a mountain.
      check(
        !occupied[i] &&
          land[i] &&
          routes[i] == EMPTY &&
          (covers[i] == EMPTY || covers[i] in 211..215),
      )
      occupied[i] = true
    }
    temples.forEach {
      val i = it.index(size)
      check(!occupied[i] && land[i] && routes[i] == EMPTY)
      occupied[i] = true
    }
    val first = armies.first().at.index(size)
    connectedLandCells = reached(land, size, first).count { it }
    if (connectedLandCells != land.count { it }) throw Redraw()
  }
}

internal fun block(i: Int, size: Int) = intArrayOf(i, i + 1, i + size, i + size + 1)

/** Flood only through shared edges. A diagonal contact does not connect two regions. */
internal fun reached(open: BooleanArray, size: Int, first: Int): BooleanArray {
  val seen = BooleanArray(open.size)
  val queue = IntArray(open.size)
  var head = 0
  var tail = 0
  fun offer(k: Int) {
    if (k in open.indices && open[k] && !seen[k]) {
      seen[k] = true
      queue[tail++] = k
    }
  }
  offer(first)
  while (head < tail) {
    val i = queue[head++]
    offer(i - size)
    if (i % size != 0) offer(i - 1)
    if (i % size != size - 1) offer(i + 1)
    offer(i + size)
  }
  return seen
}

internal class Redraw : Exception(null, null, false, false)

internal const val EMPTY = 65535
internal const val GRASS = 0
internal const val SAND = 1
internal const val SWAMP = 2
internal const val WATER = 3
internal const val HILL = 4

/**
 * Unsigned 32-bit stream used by the HD launcher. Preserve even the draws discarded by symmetry.
 */
internal class SeedStream(seed: Long) {
  private var state = seed xor 0xA341316CL

  init {
    require(seed in 0..0xffffffffL) { "Seed must be between 0 and 4294967295" }
  }

  fun below(limit: Int): Int {
    require(limit > 0)
    state = (1664525L * state + 1013904223L) and 0xffffffffL
    return ((state * limit) ushr 32).toInt()
  }

  fun choose(values: IntArray) = values[below(values.size)]
}
