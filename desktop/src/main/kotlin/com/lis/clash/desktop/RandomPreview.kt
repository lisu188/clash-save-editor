package com.lis.clash.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.lis.clash.editor.rmg.*
import java.awt.BasicStroke
import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.random.Random

internal fun randomSeed(): Long = Random.nextLong(1L shl 32)

internal fun parseSeed(text: String): Long? =
  text
    .takeIf { it.length in 1..10 && it.all { c -> c in '0'..'9' } }
    ?.toLongOrNull()
    ?.takeIf { it <= 0xffffffffL }

internal data class RandomSettings(
  val plan: RandomMapPlan = RandomMapPlan(randomSeed()),
  val hd: Boolean = false,
) {
  fun withLayout(layout: Layout): RandomSettings =
    copy(
      plan =
        if (layout == Layout.RIVER_DUEL)
          plan.copy(
            layout = layout,
            players = 2,
            humans = minOf(plan.humans, 2),
            wardens = Wardens.NONE,
            roads = true,
          )
        else plan.copy(layout = layout),
    )

  fun withPlayers(count: Int): RandomSettings =
    copy(
      plan =
        plan.copy(
          players = count,
          humans = minOf(count, plan.humans),
          wardens = if (count == 5) Wardens.NONE else plan.wardens,
        ),
    )
}

internal class RandomPreview(settings: RandomSettings, art: ClashArtwork?) {
  val classic = if (settings.hd) null else settings.plan.generate()
  val hd = if (settings.hd) World200.generate(settings.plan.seed) else null
  val map = classic?.map ?: checkNotNull(hd).map
  val overview = overview(map, art)
}

/** A small raster for fast panning. Detailed zoom draws directly from the selected installer. */
private fun overview(map: GeneratedMap, art: ClashArtwork?): ImageBitmap {
  val cell = 8
  val side = cell * map.size
  val result = BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB)
  val images = mutableMapOf<Int, BufferedImage>()
  val graphics = result.createGraphics()
  graphics.stroke = BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
  fun draw(id: Int, x: Int, y: Int): Boolean {
    if (id == 65535) return false
    val original = art?.tiles?.get(id) ?: return false
    val thumbnail =
      images.getOrPut(id) {
        val pixels = IntArray(64 * 64)
        original.readPixels(pixels)
        val source = BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB)
        source.setRGB(0, 0, 64, 64, pixels, 0, 64)
        val miniature = BufferedImage(cell, cell, BufferedImage.TYPE_INT_ARGB)
        val g = miniature.createGraphics()
        try {
          g.drawImage(
            source.getScaledInstance(cell, cell, java.awt.Image.SCALE_AREA_AVERAGING),
            0,
            0,
            null,
          )
        } finally {
          g.dispose()
        }
        miniature
      }
    graphics.drawImage(thumbnail, x, y, null)
    return true
  }
  try {
    for (i in map.cells) {
      val x = i % map.size * cell
      val y = i / map.size * cell
      val terrain = map.terrain(i)
      val road = map.road(i)
      if (!draw(terrain, x, y)) {
        graphics.color = Color(terrainColor(terrain).toArgb(), true)
        graphics.fillRect(x, y, cell, cell)
      }
      draw(map.overlay(i), x, y)
      if (road != 65535 && !draw(road, x, y)) {
        graphics.color = Color(if (road in 877..882) 0xFFE6B7 else 0xD4B682)
        for (edge in roadEdges(road)) {
          val dx =
            when (edge) {
              'E' -> 4
              'W' -> -4
              else -> 0
            }
          val dy =
            when (edge) {
              'S' -> 4
              'N' -> -4
              else -> 0
            }
          graphics.drawLine(x + 4, y + 4, x + 4 + dx, y + 4 + dy)
        }
      }
    }
  } finally {
    graphics.dispose()
  }
  return result.toComposeImageBitmap()
}
