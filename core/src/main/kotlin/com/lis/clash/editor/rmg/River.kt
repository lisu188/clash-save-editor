// World200 v4 compatibility. Derived from the original map generator in lisu188/clash-hd.
// Copyright (c) 2026 Andrzej Lis. MIT, see META-INF/clash-hd-LICENSE.txt.
package com.lis.clash.editor.rmg

/** A channel runs through the centre and ends inland, with a matching ford on the far bank. */
internal fun Landscape.river(turned: Boolean) {
  require(mirrored)
  val middle = size / 2
  val relief = noise(20 to 1, (if (size == 200) 8 else 4) to 2)
  val shape = noise(10 to 2, 5 to 1)
  val closed =
    BooleanArray(near.size) {
      near[it] || it / pitch !in 9..size - 9 || it % pitch !in 9..size - 9
    }
  fun corner(along: Int, across: Int) =
    if (turned) across * pitch + along else along * pitch + across
  data class Ford(val along: Int, val across: Int, val area: Set<Int>)
  fun place(first: Int, spread: Int, swing: Int): Ford {
    repeat(80) {
      val along = first + rng.below(spread)
      val across = middle + rng.below(2 * swing + 1) - swing
      val area = HashSet<Int>()
      for (a in -2..2) for (b in -8..9) area.add(corner(along + a, across + b))
      if (area.none { near[it] }) return Ford(along, across, area)
    }
    throw Redraw()
  }
  val fords =
    if (size == 200) listOf(place(36, 16, 26), place(66, 17, 18)) else listOf(place(28, 10, 9))
  for (ford in fords) for (k in ford.area) paired(k, closed.lastIndex) { closed[it] = true }
  val source =
    if (size == 200) corner(15 + rng.below(5), middle + rng.below(41) - 20)
    else corner(12 + rng.below(4), middle + rng.below(21) - 10)
  if (closed[source]) throw Redraw()
  val length = (if (size == 200) 7 else 4) + rng.below(4)
  val width = (if (size == 200) 9 else 4) + rng.below(6)
  val water =
    blob(
        source / pitch,
        source % pitch,
        if (turned) width else length,
        if (turned) length else width,
        shape,
        near,
      )
      .toMutableSet()
  val path = mutableListOf<Int>()
  var last = source
  for ((along, across) in fords) {
    val leg = stream(last, corner(along - 3, across), closed, relief)
    path += leg
    if (leg.size > 24 && rng.below(2) != 0) {
      val pool = leg[leg.size / 2]
      water += blob(pool / pitch, pool % pitch, 3 + rng.below(3), 3 + rng.below(3), shape, closed)
    }
    for (a in along - 3..along + 3) path.add(corner(a, across))
    last = corner(along + 3, across)
  }
  val centre = corner(middle, middle)
  path += stream(last, centre, closed, relief)
  for (i in path) for (k in block(i, pitch)) water.add(k)
  water.addAll(water.map { ground.lastIndex - it })
  val channel = solid(water)
  if (centre !in channel || source !in channel || channel.any { near[it] }) throw Redraw()
  paint(around(channel, 2), GRASS)
  paint(channel, WATER)
  keepOff(channel)
  for ((along, across, area) in fords) {
    keepOff(area, 0)
    val line =
      IntArray(5) {
        if (turned) (across + it - 2) * size + along else along * size + across + it - 2
      }
    bridges.add(line)
    bridges.add(IntArray(5) { terrain.lastIndex - line[4 - it] })
  }
}
