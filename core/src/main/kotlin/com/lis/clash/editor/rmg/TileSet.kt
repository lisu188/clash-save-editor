// World200 v4 compatibility. Derived from the original map generator in lisu188/clash-hd.
// Copyright (c) 2026 Andrzej Lis. MIT, see META-INF/clash-hd-LICENSE.txt.
package com.lis.clash.editor.rmg

/** Numeric selectors for complete tiles. Corner bits NW, NE, SE, SW. Road bits N, E, S, W. */
internal object TileSet {
  private val sides = intArrayOf(4, 12, 8, 6, 9, 2, 3, 1)

  private fun sequence(first: Int, vararg masks: Int) =
    IntArray(16) { -1 }
      .also { ids ->
        masks.forEachIndexed { index, mask -> ids[mask] = first + index }
      }

  val full = intArrayOf(0, 4, 7, 595, 165)
  private val sand = intArrayOf(-1, 19, 18, 9, 16, -1, 12, 10, 17, 11, -1, 8, 14, 13, 15, -1)
  private val marsh = sequence(20, *sides, 14, 13, 7, 11)
  private val hills = sequence(174, *sides, 14, 13, 7, 11)
  private val dunes = sequence(161, 4, 12, 8, 6, 15, 9, 2, 3, 1, 7, 14, 13, 11)
  private val coast =
    arrayOf(563, 543, 575).mapIndexed { base, first ->
      sequence(first, *sides, 11, 7, 13, 14).also {
        it[10] = 740 + base * 2
        it[5] = 741 + base * 2
      }
    }

  fun transition(low: Int, high: Int, mask: Int): Int {
    val ids =
      when {
        high == WATER && low <= SWAMP -> coast[low]
        high == SAND && low == GRASS -> sand
        high == SWAMP && low == GRASS -> marsh
        high == HILL && low == GRASS -> hills
        high == HILL && low == SAND -> dunes
        else -> throw Redraw()
      }
    return ids[mask].also { if (it < 0) throw Redraw() }
  }

  private val directions = intArrayOf(6, 12, 3, 9, 5, 10, 7, 13, 11, 14, 15)
  private val routes =
    arrayOf(
      sequence(819, *directions).apply {
        this[4] = 949
        this[1] = 950
        this[8] = 951
        this[2] = 952
      },
      intArrayOf(-1, 954, 956, 852, 953, 855, 849, 857, 955, 854, 856, 859, 850, 858, 860, 861),
      sequence(834, *directions),
    )

  // A road changes surface only on a straight, two-sided transition.
  fun crossing(from: Int, to: Int, mask: Int): Int {
    if (mask != 5 && mask != 10) return -1
    return when {
      from == GRASS && to == SAND -> if (mask == 5) 845 else 848
      from == SAND && to == GRASS -> if (mask == 5) 846 else 847
      from == GRASS && to == SWAMP -> if (mask == 5) 832 else 830
      from == SWAMP && to == GRASS -> if (mask == 5) 833 else 831
      else -> -1
    }
  }

  fun road(from: Int, to: Int, mask: Int): Int {
    val piece = if (from != to) crossing(from, to, mask) else routes[from][mask]
    if (piece == -1) throw Redraw()
    return piece
  }

  val wood = sequence(45, 4, 12, 8, 6, 15, 9, 2, 3, 1)
  val edgeTrees = sequence(59, 9, 6, 4, 12, 8, 2, 3, 1)
  val trees =
    intArrayOf(
      82,
      82,
      82,
      82,
      82,
      82,
      82,
      82,
      82,
      81,
      81,
      81,
      81,
      81,
      81,
      81,
      81,
      80,
      80,
      80,
      80,
      80,
      80,
      79,
      79,
      79,
      58,
      58,
      58,
      78,
      78,
      77,
      84,
      85,
      88,
    )

  private val outcrops =
    arrayOf(
      intArrayOf(-1, -1, 748, 199, -1, -1, 746, 197, 749, 201, 200, 200, 747, 198, 187, 187),
      intArrayOf(-1, -1, 218, 189, -1, -1, 216, 186, 219, 191, 190, 190, 217, 188, 187, 187),
    )

  fun rock(base: Int, cells: BooleanArray, i: Int, size: Int): Int {
    val left = cells[i - size - 1]
    val right = cells[i - size + 1]
    val n = cells[i - size] || left && !cells[i - 1] || right && !cells[i + 1]
    val e = cells[i + 1] || right && cells[i + size + 1]
    val w = cells[i - 1] || left && cells[i + size - 1]
    return outcrops[base][mask(n, e, cells[i + size], w)].also { if (it < 0) throw Redraw() }
  }

  fun peak(left: Boolean, right: Boolean, previous: Int) =
    when {
      !left -> intArrayOf(214, 214, 211)
      !right ->
        when (previous) {
          214 -> intArrayOf(215)
          213 -> intArrayOf(211)
          else -> intArrayOf(215, 213)
        }
      else ->
        when (previous) {
          214 -> intArrayOf(212, 213)
          211,
          212 -> intArrayOf(213, 212)
          213 -> intArrayOf(211)
          else -> intArrayOf(213, 211, 212)
        }
    }

  fun cost(terrain: Int): Int =
    when (terrain) {
      7,
      in 186..191,
      in 197..201,
      in 207..210,
      in 216..219,
      in 746..749,
      595,
      603,
      611,
      619,
      627,
      635 -> 0
      in 45..96 -> 6
      in 20..31 -> 7
      in 161..185 -> 8
      in 4..15,
      in 711..714,
      in 754..756 -> 5
      else -> 4
    }
}

internal fun mask(a: Boolean, b: Boolean, c: Boolean, d: Boolean) =
  (if (a) 1 else 0) + (if (b) 2 else 0) + (if (c) 4 else 0) + (if (d) 8 else 0)
