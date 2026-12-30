// World200 v4 compatibility. Derived from the original map generator in lisu188/clash-hd.
// Copyright (c) 2026 Andrzej Lis. MIT, see META-INF/clash-hd-LICENSE.txt.
package com.lis.clash.editor.rmg

import java.util.PriorityQueue

/** Weighted grid routing. The heading is part of the state because bends have a cost. */
internal class RoadNetwork(private val map: Landscape) {
  private val size = map.size
  private val steps = intArrayOf(-size, 1, size, -1)
  private val pure = BooleanArray(size * size)
  private val gate = IntArray(size * size)
  private val weight = IntArray(size * size)
  private val network = BooleanArray(size * size)
  private val links = map.links
  private val ground = map.ground

  init {
    val relief = map.noise(10 to 1, 5 to 2)
    for (row in 3 until size - 3) for (column in 3 until size - 3) {
      val i = row * size + column
      if (map.clear[i] || map.rock[i] || map.rock[i + size] || map.rock[i - size]) continue
      val k = i + row
      val a = ground[k]
      val b = ground[k + 1]
      val c = ground[k + size + 2]
      val d = ground[k + size + 1]
      weight[i] = 8 + ((relief[k] * relief[k]) shr 10)
      if (a == b && b == c && c == d) {
        pure[i] = a <= SWAMP
        if (a == SWAMP) weight[i] += 8
      } else if (a == b && c == d && TileSet.crossing(a, c, 5) != -1) gate[i] = 1
      else if (a == d && b == c && TileSet.crossing(a, b, 10) != -1) gate[i] = 2
    }
  }

  private data class Visit(val cost: Int, val state: Int, val from: Int) : Comparable<Visit> {
    override fun compareTo(other: Visit): Int {
      if (cost != other.cost) return cost.compareTo(other.cost)
      if (state != other.state) return state.compareTo(other.state)
      return from.compareTo(other.from)
    }
  }

  private fun route(sources: IntArray, goal: (Int) -> Boolean): List<Int> {
    val queue = PriorityQueue<Visit>()
    for (i in sources) if (pure[i]) queue.add(Visit(0, i * 5 + 4, -1))
    val done = IntArray(weight.size * 5) { -2 }
    val best = IntArray(weight.size) { Int.MAX_VALUE - 3 }
    while (queue.isNotEmpty()) {
      val (cost, state, from) = queue.remove()
      val i = state / 5
      val heading = state % 5
      if (done[state] != -2 || cost > best[i] + 3) continue
      best[i] = minOf(cost, best[i])
      done[state] = from
      if (goal(i)) {
        val path = mutableListOf<Int>()
        var node = state
        while (node >= 0) {
          path.add(node / 5)
          node = done[node]
        }
        path.reverse()
        return path
      }
      for ((turn, step) in steps.withIndex()) {
        if (heading < 4 && turn == (heading xor 2)) continue
        var next = i + step
        var total = cost + if (heading == 4 || heading == turn) 0 else 3
        if (!pure[next]) {
          // A transition must be crossed in one straight line.
          if (gate[next] != 1 + turn % 2 || !pure[next + step]) continue
          total += weight[next]
          next += step
        }
        queue.add(Visit(total + weight[next], next * 5 + turn, state))
      }
    }
    throw Redraw()
  }

  private fun link(first: Int, second: Int) {
    val turn =
      steps.indices.first { second - first == steps[it] || second - first == 2 * steps[it] }
    val head = 1 shl turn
    val back = 1 shl (turn xor 2)
    var i = first
    while (i != second) {
      val j = i + steps[turn]
      links[i] = links[i] or head
      links[j] = links[j] or back
      if (map.mirrored) {
        val a = links.lastIndex - i
        val b = links.lastIndex - j
        links[a] = links[a] or back
        links[b] = links[b] or head
      }
      i = j
    }
  }

  private fun join(path: List<Int>) {
    for (j in 1 until path.size) link(path[j - 1], path[j])
    for (i in path) map.paired(i, links.lastIndex) { k ->
      network[k] = true
      for (step in steps) weight[k + step] += 12
    }
  }

  fun doors(at: Place): IntArray {
    val i = at.index(size)
    return intArrayOf(i - 2 * size, i + 3, i + 3 * size, i - 2)
  }

  /** Reuse one entrance per zone so a chain of roads never breaks at an occupied castle. */
  fun connect(first: Place, second: Place) {
    fun entrances(at: Place): IntArray {
      val choices = doors(at)
      return choices.firstOrNull { network[it] }?.let { intArrayOf(it) } ?: choices
    }
    val targets = entrances(second)
    join(route(entrances(first)) { it in targets })
  }

  fun attach(sources: IntArray) {
    if (sources.none { network[it] }) join(route(sources) { network[it] })
  }

  fun hdCrossing(start: Place) {
    val crossings = map.bridges.associate { it.first() to it.last() }
    val first = route(doors(start)) { it in crossings }
    join(first)
    val opposite = first.mapTo(HashSet()) { links.lastIndex - it }
    join(route(intArrayOf(crossings.getValue(first.last()))) { it in opposite })
  }

  fun finish() {
    for (line in map.bridges) {
      attach(intArrayOf(line.first()))
      attach(intArrayOf(line.last()))
    }
    for (site in map.sites) attach(doors(site))
    for (line in map.bridges) for (j in 1 until line.size) link(line[j - 1], line[j])
    val spans = BooleanArray(links.size)
    for (line in map.bridges) for (j in 1..3) spans[line[j]] = true
    for (i in links.indices) {
      if (links[i] == 0 || spans[i]) continue
      val k = i + i / size
      map.roads[i] = TileSet.road(ground[k], ground[k + size + 2], links[i])
    }
    for (line in map.bridges) {
      val horizontal = line[1] - line[0] == 1
      val across = if (horizontal) size else 1
      for (j in 1..3) {
        val i = line[j]
        if (map.terrain[i] != TileSet.full[WATER]) throw Redraw()
        map.terrain[i] = 603
        map.roads[i] = (if (horizontal) 876 else 879) + j
        map.terrain[i - across] = if (horizontal) 619 else 635
        map.terrain[i + across] = if (horizontal) 627 else 611
      }
    }
  }
}
