package com.lis.clash.desktop

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.lis.clash.UnitTypes
import java.awt.image.BufferedImage
import java.nio.file.Path

internal val LocalArtwork = staticCompositionLocalOf<ClashArtwork?> { null }

/** Drawn only from the user's verified offline setup. No game files are stored by the editor. */
internal class ClashArtwork
private constructor(
  val installer: Path,
  val set: Int,
  val tiles: Map<Int, ImageBitmap>,
  private val buildings: Map<Int, ImageBitmap>,
  private val figures: Map<Pair<Int, Int>, ImageBitmap>,
  private val portraits: Map<Pair<Int, Int>, ImageBitmap>,
  val flags: Map<Int, ImageBitmap>,
  val navigation: Map<WorkspacePage, ImageBitmap>,
  val frameTop: ImageBitmap?,
  val frameBottom: ImageBitmap?,
  val wood: ImageBitmap?,
  val parchment: ImageBitmap?,
  val crest: ImageBitmap?,
  val title: ImageBitmap?,
  val backdrop: ImageBitmap?,
) {
  fun figure(owner: Int, type: Int) = figures[owner to type]

  fun portrait(owner: Int, type: Int) = portraits[owner to type]

  /** The four pieces are indexed across each row, starting with the upper left. */
  fun building(owner: Int, type: Int, row: Int, column: Int): ImageBitmap? {
    if (owner !in 0..4 || type !in 0..2) return null
    if (type == 0) return buildings[3 + owner]
    return buildings[(if (type == 1) 57 else 237) + 4 * owner + row * 2 + column]
  }

  companion object {
    fun load(path: Path, set: Int = 1, progress: (Int) -> Unit = {}): ClashArtwork {
      require(set in 1..3)
      val source = path.toAbsolutePath().normalize()
      return GogGraphics.read(source, progress) { reader ->
        val small = reader.read(GraphicsPart.INTERFACE)
        val palette = pcxPalette(small.bytes("GFX/PALETTE.PCX"))
        val normal = reader.read(GraphicsPart.MAP)
        progress(80)
        fun ui(name: String, number: Int = 0): ImageBitmap? {
          val group =
            when {
              name == "FRAME" -> "GFX/BATTLE"
              name.endsWith("_I") -> "GFX/UNITS_I"
              else -> "GFX"
            }
          return small.sprite("$group/$name", number, palette)?.toComposeImageBitmap()
        }
        val tiles = buildMap {
          for (index in 0..962) {
            normal.sprite("GFX/BACKGR$set", index, palette)?.toComposeImageBitmap()?.let {
              if (it.width == 64 && it.height == 64) put(index, it)
            }
          }
        }
        require(0 in tiles) { "No usable 64×64 terrain tiles for the selected artwork set." }
        val buildings = buildMap {
          for (index in (3..7) + (57..76) + (237..256)) ui("BUILDIN$set", index)?.let {
            put(index, it)
          }
        }
        val figures = mutableMapOf<Pair<Int, Int>, ImageBitmap>()
        val portraits = mutableMapOf<Pair<Int, Int>, ImageBitmap>()
        for (unit in UnitTypes.all) {
          val name = unit.folder.uppercase()
          for (player in 0..4) {
            val key = player to unit.id
            normal.sprite("GFX/UNITS_GO/$name${player+1}", 0, palette)?.let {
              figures[key] = it.toComposeImageBitmap()
            }
            val portrait = ui("${name}${player+1}_I") ?: ui("INFO${player+1}", unit.id)
            portrait?.let { portraits[key] = it }
          }
        }
        val navigation = buildMap {
          for ((page, id) in
            mapOf(
              WorkspacePage.MAP to 0,
              WorkspacePage.ARMIES to 6,
              WorkspacePage.BUILDINGS to 26,
              WorkspacePage.PLAYERS to 2,
              WorkspacePage.SCENARIO to 10,
            )) {
            ui("MAP_BUTT", id)?.let { put(page, it) }
          }
        }
        progress(90)
        ClashArtwork(
            source,
            set,
            tiles,
            buildings,
            figures,
            portraits,
            buildMap { for (index in 0..4) ui("FLAG", 16 * index)?.let { put(index, it) } },
            navigation,
            ui("FRAME"),
            ui("FRAME", 2),
            ui("OKNO1"),
            ui("PERGAMIN", 2),
            ui("INFO", 1),
            decodePcx(reader.read(GraphicsPart.TITLE).bytes("TITLE.GFX")).toComposeImageBitmap(),
            decodePcx(reader.read(GraphicsPart.MENU).bytes("GFX/MENU/MAIN.GFX"))
              .toComposeImageBitmap(),
          )
          .also { progress(100) }
      }
    }

    private fun pcxPalette(data: ByteArray): IntArray {
      val start = data.size - 768
      require(start > 128 && data[start - 1].toInt() == 12)
      fun u8(i: Int) = data[i].toInt() and 255
      return IntArray(256) {
        val i = start + 3 * it
        (255 shl 24) or (u8(i) shl 16) or (u8(i + 1) shl 8) or u8(i + 2)
      }
    }

    /** Single-plane indexed PCX. Decode row padding as well as visible pixels. */
    internal fun decodePcx(data: ByteArray): BufferedImage {
      fun u8(i: Int) = data[i].toInt() and 255
      fun u16(i: Int) = u8(i) or (u8(i + 1) shl 8)
      require(data.size >= 897 && u8(0) == 10 && u8(2) == 1 && u8(3) == 8 && u8(65) == 1)
      val width = u16(8) - u16(4) + 1
      val height = u16(10) - u16(6) + 1
      val stride = u16(66)
      val palette = data.size - 769
      require(width in 1..1024 && height in 1..768 && stride in width..1024 && u8(palette) == 12)
      val colors = pcxPalette(data)
      val pixels = IntArray(stride * height)
      var source = 128
      var cursor = 0
      while (cursor < pixels.size) {
        require(source < palette)
        val token = u8(source++)
        val count = if (token >= 192) token and 63 else 1
        val index =
          if (token >= 192) {
            require(source < palette)
            u8(source++)
          } else token
        require(count > 0 && cursor + count <= pixels.size)
        pixels.fill(colors[index], cursor, cursor + count)
        cursor += count
      }
      return BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).apply {
        setRGB(0, 0, width, height, pixels, 0, stride)
      }
    }
  }
}
