// World200 v4 compatibility. Derived from the original map generator in lisu188/clash-hd.
// Copyright (c) 2026 Andrzej Lis. MIT, see META-INF/clash-hd-LICENSE.txt.
package com.lis.clash.editor.rmg

import kotlin.math.abs

/** Fill whole canopies before scattering single trees. Roads and army yards stay unobstructed. */
internal fun Landscape.plant(forestPercent: Int = 22, scatterTreasures: Boolean = true) {
  val noise = noise(20 to 2, 10 to 2, 5 to 1)
  val free = BooleanArray(terrain.size)
  val region = BooleanArray(terrain.size)
  for (row in 1 until size - 1) for (column in 1 until size - 1) {
    val i = row * size + column
    // V4 rolls single trees on grass below peaks too. Only complete canopies exclude peaks.
    free[i] =
      terrain[i] == 0 &&
        !bare[i] &&
        links[i] == 0 &&
        (overlay[i] == EMPTY || overlay[i] in 211..215)
  }
  val end = if (mirrored) terrain.size / 2 else terrain.size - size
  val values = IntArray(end) { noise[it + it / size] }
  val samples = values.filterIndexed { i, _ -> free[i] }
  if (samples.isEmpty()) throw Redraw()
  val threshold = level(samples.toIntArray(), forestPercent)
  for (i in size until end) {
    val candidate = free[i] && values[i] > threshold && !rock[i - size] && !rock[i + size]
    paired(i, terrain.lastIndex) { region[it] = candidate }
  }

  fun wood(i: Int, h: Int, w: Int) {
    for (dy in 0 until h) for (dx in 0 until w) {
      val bits =
        mask(dy > 0 && dx > 0, dy > 0 && dx < w - 1, dy < h - 1 && dx < w - 1, dy < h - 1 && dx > 0)
      val k = i + dy * size + dx
      terrain[k] = TileSet.wood[bits]
      region[k] = false
      free[k] = false
    }
    for (y in 1 until h - 2) for (x in 1 until w - 2) {
      val k = i + y * size + x
      if (
        terrain[k] == 49 &&
          terrain[k + 1] == 49 &&
          terrain[k + size] == 49 &&
          terrain[k + size + 1] == 49 &&
          rng.below(3) == 0
      )
        stamp(k, 54)
    }
  }

  for (least in 4 downTo 2) for (i in 0 until end) {
    if (!region[i]) continue
    var bestHeight = 0
    var bestWidth = 0
    var limit = 9
    for (height in 1..9) {
      val row = i + (height - 1) * size
      var width = 0
      while (width < limit && region[row + width]) width++
      limit = width
      if (width < least) break
      if (height >= least && height * width >= bestHeight * bestWidth) {
        bestWidth = width
        bestHeight = height
      }
    }
    if (bestHeight == 0) continue
    val partner = terrain.lastIndex - (i + (bestHeight - 1) * size + bestWidth - 1)
    if (
      mirrored &&
        abs(partner / size - i / size) < bestHeight &&
        abs(partner % size - i % size) < bestWidth
    )
      continue
    wood(i, bestHeight, bestWidth)
    if (mirrored) wood(partner, bestHeight, bestWidth)
  }

  fun grassDetail(): Int =
    when (rng.below(1000)) {
      in 0..7 -> 1
      in 8..12 -> 3
      in 13..14 -> 67
      in 15..24 -> 751
      in 25..33 -> if (scatterTreasures) 752 else 0
      in 34..41 -> 753
      else -> 0
    }

  fun sandDetail(): Int =
    when (rng.below(1000)) {
      in 0..11 -> 5
      in 12..19 -> 6
      in 20..28 -> 754
      in 29..37 -> if (scatterTreasures) 755 else 4
      in 38..43 -> 756
      else -> 4
    }

  for (i in size until end) {
    val tile =
      when {
        free[i] -> {
          val chance = if (region[i]) 480 else 12 + maxOf(0, 45 + values[i] - threshold) * 4
          if (rng.below(1000) < chance) rng.choose(TileSet.trees) else grassDetail()
        }
        terrain[i] == 4 && !bare[i] && links[i] == 0 -> sandDetail()
        terrain[i] in 8..19 && links[i] == 0 && rng.below(9) == 0 -> {
          val bits = cornerMask(i, SAND)
          val piece = TileSet.edgeTrees[bits]
          if (piece >= 0) {
            terrain[i] = piece
            if (mirrored)
              terrain[terrain.lastIndex - i] =
                TileSet.edgeTrees[((bits shl 2) or (bits shr 2)) and 15]
          }
          continue
        }
        else -> continue
      }
    paired(i, terrain.lastIndex) { terrain[it] = tile }
  }
}
