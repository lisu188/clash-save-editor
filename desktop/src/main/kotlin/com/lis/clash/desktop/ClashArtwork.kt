package com.lis.clash.desktop

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.lis.clash.UnitTypes
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import javax.imageio.stream.MemoryCacheImageInputStream

internal val LocalArtwork = staticCompositionLocalOf<ClashArtwork?> { null }

/**
 * Optional artwork from a local graphics export. No files are copied to a project or distribution.
 */
internal class ClashArtwork
private constructor(
  val directory: Path,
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
    fun locate(root: Path): Path? =
      listOf("", "DATA/output", "data/output", "output")
        .map { root.resolve(it).toAbsolutePath().normalize() }
        .firstOrNull { Files.isDirectory(it.resolve("normal/BACKGR1_S32")) }

    fun load(root: Path, set: Int = 1): ClashArtwork {
      require(set in 1..3)
      val source =
        requireNotNull(locate(root)) {
          "Choose a Clash folder containing DATA/output/normal/BACKGR1_S32 or its exported artwork folder."
        }
      fun sprite(section: String, name: String, number: Int = 0): ImageBitmap? {
        val group = "${name}_S32"
        return readPng(source.resolve("$section/$group/${group}_$number.png"))
      }
      fun ui(name: String, number: Int = 0) = sprite("minimum", name, number)
      val tiles = buildMap {
        for (index in 0..962) {
          sprite("normal", "BACKGR$set", index)?.let {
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
          sprite("normal", "$name${player+1}")?.let { figures[key] = it }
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
      return ClashArtwork(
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
        readPcx(source.resolve("gfx3/TITLE_GFX.PCX")),
        readPcx(source.resolve("maximum/MAIN_GFX.PCX")),
      )
    }

    private fun readPng(path: Path): ImageBitmap? {
      if (!Files.isRegularFile(path)) return null
      return try {
        if (Files.size(path) !in 33..1_048_576L) return null
        Files.newInputStream(path).use { input ->
          MemoryCacheImageInputStream(input).use { stream ->
            val reader = ImageIO.getImageReadersByFormatName("png").next()
            try {
              reader.setInput(stream, true, true)
              if (reader.getWidth(0) !in 1..640 || reader.getHeight(0) !in 1..480) return null
              reader.read(0).toComposeImageBitmap()
            } finally {
              reader.dispose()
            }
          }
        }
      } catch (_: Exception) {
        null
      }
    }

    private fun readPcx(path: Path): ImageBitmap? =
      try {
        if (!Files.isRegularFile(path) || Files.size(path) !in 897..1_048_576L) null
        else decodePcx(Files.readAllBytes(path)).toComposeImageBitmap()
      } catch (_: Exception) {
        null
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
      val colors =
        IntArray(256) {
          val i = palette + 1 + 3 * it
          (255 shl 24) or (u8(i) shl 16) or (u8(i + 1) shl 8) or u8(i + 2)
        }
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
