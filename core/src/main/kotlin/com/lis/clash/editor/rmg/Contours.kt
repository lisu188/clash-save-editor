// World200 v4 compatibility. Derived from the original map generator in lisu188/clash-hd.
// Copyright (c) 2026 Andrzej Lis. MIT, see META-INF/clash-hd-LICENSE.txt.
package com.lis.clash.editor.rmg

import java.util.PriorityQueue
import kotlin.math.abs

/** Value noise on shared tile corners. Integer interpolation keeps the seed stable across CPUs. */
internal fun Landscape.noise(vararg octaves: Pair<Int, Int>): IntArray {
  val total = IntArray(ground.size)
  val lastRow = if (mirrored) size / 2 else size
  for ((step, weight) in octaves) {
    require(size % step == 0)
    val width = size / step + 1
    val grid = IntArray(width * width) { rng.below(256) }
    if (mirrored) for (i in 0 until grid.size / 2) grid[grid.lastIndex - i] = grid[i]
    val blend = IntArray(step) { d -> d * d * (3 * step - 2 * d) * 256 / (step * step * step) }
    val line = IntArray(width)
    for (y in 0..lastRow) {
      val fy = blend[y % step]
      val top = y / step * width
      for (node in line.indices) {
        val a = grid[top + node]
        line[node] = a * 256 + if (fy == 0) 0 else (grid[top + width + node] - a) * fy
      }
      var k = y * pitch
      for (x in 0 until width - 1) {
        val base = line[x] * 256
        val slope = line[x + 1] - line[x]
        for (fx in blend) total[k++] += (weight * (base + slope * fx)) shr 16
      }
      total[k] += (weight * line.last()) shr 8
    }
  }
  val weights = octaves.sumOf { it.second }
  for (i in 0..(if (mirrored) total.size / 2 else total.lastIndex)) {
    total[i] /= weights
    if (mirrored) total[total.lastIndex - i] = total[i]
  }
  return total
}

internal fun level(values: IntArray, percent: Int) =
  values.sortedArray()[values.size * (100 - percent) / 100]

internal fun Landscape.around(points: Set<Int>, radius: Int = 1): Set<Int> = buildSet {
  for (i in points) for (dy in -radius..radius) for (dx in -radius..radius) add(i + dy * pitch + dx)
}

internal fun Landscape.blob(
  row: Int,
  column: Int,
  h: Int,
  w: Int,
  noise: IntArray,
  avoid: BooleanArray,
): Set<Int> {
  val points = HashSet<Int>()
  for (y in maxOf(6, row - 2 * h)..minOf(size - 6, row + 2 * h)) {
    for (x in maxOf(6, column - 2 * w)..minOf(size - 6, column + 2 * w)) {
      val i = y * pitch + x
      val a = (y - row) * w
      val b = (x - column) * h
      if (!avoid[i] && (a * a + b * b) * 256 / (h * h * w * w) < 70 + noise[i] * 3 / 2)
        points.add(i)
    }
  }
  return solid(points)
}

/** Remove thin peninsulas and offshoots. Fill gaps that a whole tile cannot reach from outside. */
internal fun Landscape.solid(points: Set<Int>): MutableSet<Int> {
  val remaining = HashSet<Int>()
  for (i in points) {
    if (i + 1 in points && i + pitch in points && i + pitch + 1 in points) {
      remaining.add(i)
      remaining.add(i + 1)
      remaining.add(i + pitch)
      remaining.add(i + pitch + 1)
    }
  }
  var kept = HashSet<Int>()
  val pending = ArrayDeque<Int>()
  val steps = intArrayOf(-pitch, -1, 1, pitch)
  for (first in remaining.sorted()) {
    if (!remaining.remove(first)) continue
    val part = HashSet<Int>()
    pending.add(first)
    while (pending.isNotEmpty()) {
      val i = pending.removeLast()
      part.add(i)
      for (d in steps) if (remaining.remove(i + d)) pending.add(i + d)
    }
    if (part.size > kept.size) kept = part
  }
  while (kept.isNotEmpty()) {
    val top = kept.min() / pitch - 2
    val bottom = kept.max() / pitch + 1
    val left = kept.minOf { it % pitch } - 2
    val right = kept.maxOf { it % pitch } + 1
    val outside = HashSet<Int>()
    val seen = hashSetOf(top * pitch + left)
    pending.add(seen.first())
    while (pending.isNotEmpty()) {
      val i = pending.removeLast()
      outside.add(i)
      outside.add(i + 1)
      outside.add(i + pitch)
      outside.add(i + pitch + 1)
      for (d in steps) {
        val k = i + d
        if (
          k / pitch in top..bottom &&
            k % pitch in left..right &&
            seen.add(k) &&
            k !in kept &&
            k + 1 !in kept &&
            k + pitch !in kept &&
            k + pitch + 1 !in kept
        )
          pending.add(k)
      }
    }
    val more = HashSet<Int>()
    for (y in top..bottom + 1) for (x in left..right + 1) {
      val i = y * pitch + x
      if (i !in outside && i !in kept) more.add(i)
    }
    if (more.isEmpty())
      for (i in kept) {
        if (i + pitch in kept) continue
        for (dx in intArrayOf(-1, 1)) if (i + dx !in kept && i + pitch + dx in kept) {
          more.add(i + dx)
          more.add(i + pitch)
        }
      }
    if (more.isEmpty()) break
    kept.addAll(more)
  }
  return kept
}

internal fun Landscape.compactRidge(cells: MutableSet<Int>) {
  val steps = intArrayOf(1, size)
  while (true) {
    val more = HashSet<Int>()
    for (i in cells) {
      for (d in steps) if (i + d !in cells) {
        if (i + 2 * d in cells) more.add(i + d)
        else if (i + 3 * d in cells) {
          more.add(i + d)
          more.add(i + 2 * d)
        }
      }
      if (i - 1 !in cells && i + 1 !in cells) more.add(i + 1)
    }
    if (more.isEmpty()) return
    cells.addAll(more)
  }
}

/**
 * Route on the corner grid. Reinsert an orthogonal step at each diagonal to keep the river wide.
 */
internal fun Landscape.stream(
  source: Int,
  target: Int,
  closed: BooleanArray,
  relief: IntArray,
): List<Int> {
  data class Visit(val distance: Int, val index: Int)
  val queue = PriorityQueue(compareBy(Visit::distance, Visit::index))
  val cost = IntArray(ground.size) { Int.MAX_VALUE }
  val parent = IntArray(ground.size)
  val directions = intArrayOf(-pitch, -1, 1, pitch, -pitch - 1, -pitch + 1, pitch - 1, pitch + 1)
  cost[source] = 0
  queue.add(Visit(0, source))
  while (queue.isNotEmpty()) {
    val (distance, i) = queue.remove()
    if (i == target) break
    if (distance > cost[i]) continue
    for ((turn, d) in directions.withIndex()) {
      val k = i + d
      if (closed[k]) continue
      val length = if (turn < 4) 5 else 7
      val next = distance + length * (3 + ((relief[k] * relief[k]) shr 10))
      if (next < cost[k]) {
        parent[k] = i
        cost[k] = next
        queue.add(Visit(next, k))
      }
    }
  }
  if (cost[target] == Int.MAX_VALUE) throw Redraw()
  val path = mutableListOf(target)
  while (path.last() != source) {
    val i = path.last()
    val k = parent[i]
    if (abs(i - k) != 1 && abs(i - k) != pitch) path.add(i / pitch * pitch + k % pitch)
    path.add(k)
  }
  path.reverse()
  return path
}
