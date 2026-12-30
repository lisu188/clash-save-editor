// World200 v4 compatibility. Derived from the original map generator in lisu188/clash-hd.
// Copyright (c) 2026 Andrzej Lis. MIT, see META-INF/clash-hd-LICENSE.txt.
package com.lis.clash.editor.rmg

/** Construction grid. Materials are attached to shared corners until the last rendering pass. */
internal class Landscape(val size: Int, val rng: SeedStream, val mirrored: Boolean) {
  val pitch = size + 1
  val ground = IntArray(pitch * pitch)
  val fixed = BooleanArray(ground.size)
  val near = BooleanArray(ground.size)
  val terrain = IntArray(size * size)
  val overlay = IntArray(terrain.size) { EMPTY }
  val roads = IntArray(terrain.size) { EMPTY }
  val rock = BooleanArray(terrain.size)
  val clear = BooleanArray(terrain.size) // keep paths off buildings, yards and army starts
  val bare = BooleanArray(terrain.size) // keep trees and details off these cells
  val links = IntArray(terrain.size)
  val sites = mutableListOf<Place>()
  val bridges = mutableListOf<IntArray>()
  private val ridges = mutableListOf<List<Int>>()

  init {
    // The game extends the bottom row when scrolling. Both edge rows must stay plain.
    for (row in intArrayOf(0, 1, size - 1, size)) fixed.fill(true, row * pitch, (row + 1) * pitch)
  }

  inline fun paired(i: Int, last: Int, action: (Int) -> Unit) {
    action(i)
    if (mirrored) action(last - i)
  }

  fun paint(points: Set<Int>, material: Int) {
    for (i in points) paired(i, ground.lastIndex) {
      ground[it] = material
      fixed[it] = true
    }
  }

  fun keepOff(points: Set<Int>, radius: Int = 5) {
    for (i in points) paired(i, near.lastIndex) { k ->
      for (y in -radius..radius) {
        val center = k + y * pitch
        near.fill(true, center - radius, center + radius + 1)
      }
    }
  }

  private fun room(points: Set<Int>): Boolean {
    if (points.isEmpty() || points.any { near[it] }) return false
    val top = points.min() / pitch
    val bottom = points.max() / pitch
    val left = points.minOf { it % pitch }
    val right = points.maxOf { it % pitch }
    if (minOf(top, left) < 6 || maxOf(bottom, right) > size - 6) return false
    return !mirrored ||
      bottom * 2 + 5 < size ||
      top * 2 - 5 > size ||
      right * 2 + 5 < size ||
      left * 2 - 5 > size
  }

  fun desert(percent: Int, vararg octaves: Pair<Int, Int>) {
    val noise = noise(*octaves)
    val threshold = level(noise, percent)
    for (i in noise.indices) if (noise[i] > threshold && !fixed[i]) ground[i] = SAND
  }

  fun zone(at: Place, before: Int, after: Int, base: Int, margin: Int = 3) {
    val points = HashSet<Int>()
    for (y in at.row - before..at.row + after) for (x in at.column - before..at.column + after) {
      points.add(y * pitch + x)
    }
    paint(points, base)
    keepOff(points, margin)
  }

  fun yard(layer: BooleanArray, at: Place, before: Int = 1, after: Int = 2) {
    for (y in at.row - before..at.row + after) for (x in at.column - before..at.column + after) {
      paired(y * size + x, layer.lastIndex) { layer[it] = true }
    }
  }

  fun foundation(site: Place) {
    zone(site, 2, 4, ground[(site.row + 1) * pitch + site.column + 1])
    yard(clear, site)
    yard(bare, site)
  }

  fun patches(material: Int, count: Int, least: Int, spread: Int) {
    val shape = noise(10 to 1, 5 to 2)
    var left = count
    repeat(count * 14) {
      if (left == 0) return
      var y = 14 + rng.below(size - 27)
      var x = 14 + rng.below(size - 27)
      val center = y * pitch + x
      if (near[center]) return@repeat
      val patch = HashSet<Int>()
      repeat(1 + rng.below(3)) {
        val h = least + rng.below(spread)
        val w = least + rng.below(spread)
        patch += blob(y, x, h, w, shape, near)
        y += rng.below(2 * h + 1) - h
        x += rng.below(2 * w + 1) - w
      }
      val points = solid(patch)
      if (points.size < 3 * least * least || !room(points)) return@repeat
      paint(around(points), if (material == WATER) ground[center] else GRASS)
      paint(points, material)
      keepOff(points)
      left--
    }
  }

  fun mountains(count: Int) {
    var left = count
    repeat(count * 14) {
      if (left == 0) return
      var row = 8 + rng.below(size - 16)
      var column = 8 + rng.below(size - 16)
      val direction = rng.below(4)
      val cells = HashSet<Int>()
      for (part in 0 until 4 + rng.below(8)) {
        val h = 1 + rng.below(3)
        val w = 3 + rng.below(3)
        if (row < 6 || row + h > size - 7 || column < 6 || column + w > size - 7) break
        for (dy in 0 until h) for (dx in 0 until w) cells.add((row + dy) * size + column + dx)
        if (direction == 0) {
          row += rng.below(3) - 1
          column += w - 1
        } else {
          row += h
          column +=
            when (direction) {
              1 -> rng.below(3) - 1
              2 -> 1 + rng.below(2)
              else -> -(1 + rng.below(2))
            }
        }
      }
      compactRidge(cells)
      val points = HashSet<Int>()
      for (i in cells) for (k in block(i + i / size, pitch)) points.add(k)
      if (cells.size < 14 || !room(points)) return@repeat
      paint(points, ground[points.min()])
      keepOff(points)
      for (i in cells) paired(i, rock.lastIndex) { rock[it] = true }
      ridges.add(cells.sorted())
      left--
    }
  }

  fun hills(count: Int) {
    val shape = noise(5 to 2, 4 to 1)
    var left = count
    repeat(count * 14) {
      if (left == 0) return
      val row: Int
      val column: Int
      if (ridges.isNotEmpty() && rng.below(3) != 0) {
        val ridge = ridges[rng.below(ridges.size)]
        val i = ridge[rng.below(ridge.size)]
        row = i / size + rng.below(17) - 8
        column = i % size + rng.below(17) - 8
      } else {
        row = 8 + rng.below(size - 15)
        column = 8 + rng.below(size - 15)
      }
      if (row !in 8..size - 8 || column !in 8..size - 8) return@repeat
      val points = blob(row, column, 2 + rng.below(4), 2 + rng.below(4), shape, fixed)
      val ring = around(points)
      if (points.size < 6 || ring.any { fixed[it] || mirrored && ground.lastIndex - it in ring })
        return@repeat
      paint(ring, ground[row * pitch + column])
      paint(points, HILL)
      left--
    }
  }

  /** Repair checkerboard corners. There is no diagonal-only sand transition. */
  fun mend() {
    val work = ArrayDeque<Int>()
    for (i in 0 until ground.size - pitch) work.add(i)
    while (work.isNotEmpty()) {
      val i = work.removeFirst()
      if (i % pitch == size) continue
      val a = ground[i]
      val b = ground[i + 1]
      if (a == b || a + b != SAND || ground[i + pitch + 1] != a || ground[i + pitch] != b) continue
      val order =
        if (a == SAND) intArrayOf(i, i + pitch + 1, i + 1, i + pitch)
        else intArrayOf(i + 1, i + pitch, i, i + pitch + 1)
      val change = order.firstOrNull { !fixed[it] } ?: throw Redraw()
      val replacement = 1 - ground[change]
      paired(change, ground.lastIndex) { k ->
        if (replacement == SAND) fixed[k] = true
        ground[k] = replacement
        for (v in intArrayOf(k - pitch - 1, k - pitch, k - 1, k)) if (
          v in 0 until ground.size - pitch
        )
          work.add(v)
      }
    }
  }

  fun cornerMask(i: Int, high: Int): Int {
    val k = i + i / size
    return mask(
      ground[k] == high,
      ground[k + 1] == high,
      ground[k + pitch + 1] == high,
      ground[k + pitch] == high,
    )
  }

  fun stamp(i: Int, first: Int) {
    terrain[i] = first
    terrain[i + 1] = first + 1
    terrain[i + size] = first + 2
    terrain[i + size + 1] = first + 3
  }

  fun tiles() {
    for (i in terrain.indices) {
      val k = i + i / size
      val a = ground[k]
      val b = ground[k + 1]
      val c = ground[k + pitch + 1]
      val d = ground[k + pitch]
      if (a == b && b == c && c == d) {
        terrain[i] = TileSet.full[a]
        continue
      }
      val low = minOf(minOf(a, b), minOf(c, d))
      val high = maxOf(maxOf(a, b), maxOf(c, d))
      val piece = TileSet.transition(low, high, cornerMask(i, high))
      if (high == WATER) {
        terrain[i] = TileSet.full[WATER]
        overlay[i] = piece
      } else terrain[i] = piece
    }
    for (site in sites) {
      val i = site.index(size)
      stamp(i, if (ground[i + site.row] == GRASS) 707 else 711)
    }
    for (i in size until terrain.size - size) {
      if (!rock[i]) continue
      terrain[i] = TileSet.rock(ground[i + i / size], rock, i, size)
      if (!rock[i - size]) {
        overlay[i - size] =
          rng.choose(TileSet.peak(rock[i - 1], rock[i + 1], overlay[i - size - 1]))
      }
    }
    for (i in size until terrain.size - size) {
      if (
        terrain[i] == 187 &&
          terrain[i + 1] == 187 &&
          terrain[i + size] == 187 &&
          terrain[i + size + 1] == 187 &&
          rng.below(3) == 0
      )
        stamp(i, 207)
    }
  }
}
