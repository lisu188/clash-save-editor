package com.lis.clash.desktop

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.*
import org.junit.jupiter.api.condition.EnabledIfSystemProperty
import org.junit.jupiter.api.io.TempDir

class GogGraphicsTest {
  @Test
  fun refusesDirectoriesAndRenamedFilesWithoutRunningOrWritingAnything(@TempDir temp: Path) {
    val p = temp.resolve(GogGraphics.INSTALLER_NAME)
    for (path in listOf(p, temp)) {
      assertFailsWith<IllegalArgumentException> {
        GogGraphics.read(path) { fail("Consumed an invalid installation") }
      }
    }
    val content = "MZ test fixture"
    Files.writeString(p, content)
    assertFailsWith<IllegalArgumentException> {
      GogGraphics.read(p) { fail("Accepted a filename without validation") }
    }
    assertEquals(content, Files.readString(p))
    Files.list(temp).use { assertEquals(1L, it.count()) }
  }

  @Test
  fun literalsTransparencyAndCrossFrameReferencesAreBounded() {
    val table = ByteBuffer.allocate(4096 + 14 + 16).order(ByteOrder.LITTLE_ENDIAN)
    table.putInt(0, 4096)
    table.putInt(4, 4110)
    // Two literal pixels followed by one transparent cell.
    table.position(4096).putShort(3).putShort(1)
    table.position(4106).put(2).put(1).put(2).put(129.toByte())
    table.position(4110).putShort(3).putShort(1)
    table.position(4120).put(0).putInt(15).put(129.toByte())
    val palette = IntArray(256) { 0xFF112200.toInt() + it }
    for (frame in 0..1) {
      val image = decodeSprite(table, frame, palette)
      assertEquals(3, image.width)
      assertEquals(1, image.height)
      assertEquals(0xFF112201.toInt(), image.getRGB(0, 0))
      assertEquals(0xFF112202.toInt(), image.getRGB(1, 0))
      assertEquals(0, image.getRGB(2, 0))
    }
    for (bad in listOf(-1, 0, 1, 16, Int.MAX_VALUE)) {
      table.putInt(4121, bad)
      assertFailsWith<IllegalArgumentException> { decodeSprite(table, 1, palette) }
    }
    table.put(4106, 4)
    assertFailsWith<IllegalArgumentException> { decodeSprite(table, 0, palette) }
    table.putShort(4096, 32767)
    assertFailsWith<IllegalArgumentException> { decodeSprite(table, 0, palette) }
  }

  @Test
  fun directoryRespectsSparseSlotsAndRejectsBadBoundsAndCycles() {
    val root = ByteBuffer.allocate(120).order(ByteOrder.LITTLE_ENDIAN)
    root.putInt(0x73726c6c).putInt(1).putInt(2)
    root.position(46).put("GFX".toByteArray())
    root.position(60).putInt(2).putInt(72).putInt(26)
    root.position(72).putInt(1).put("TEST.PCX".toByteArray())
    root.position(90).putInt(1).putInt(102).putInt(1).put(42)
    assertContentEquals(byteArrayOf(42), GraphicsArchive(root.array()).bytes("GFX/TEST.PCX"))
    root.putInt(94, Int.MAX_VALUE)
    assertFailsWith<IllegalArgumentException> { GraphicsArchive(root.array()) }
    root.position(90).putInt(2).putInt(72).putInt(26)
    assertFailsWith<IllegalArgumentException> { GraphicsArchive(root.array()) }
    root.putInt(8, Int.MAX_VALUE)
    assertFailsWith<IllegalArgumentException> { GraphicsArchive(root.array()) }
  }

  @Test
  @EnabledIfSystemProperty(named = "clash.gog.installer", matches = ".+")
  fun verifiesEveryArchiveAgainstTheSelectedLocalInstaller() {
    val setup = Path.of(System.getProperty("clash.gog.installer"))
    val progress = mutableListOf<Int>()
    GogGraphics.read(setup, { progress.add(it) }) { reader ->
      val palette = IntArray(256) { -1 }
      val ui = reader.read(GraphicsPart.INTERFACE)
      assertEquals(335, ui.sprite("GFX/BATTLE/FRAME", 0, palette)?.width)
      assertEquals(14, ui.sprite("GFX/FLAG", 16, palette)?.height)
      assertEquals(64, ui.sprite("GFX/BUILDIN1", 237, palette)?.width)
      assertEquals(64, ui.sprite("GFX/MAP_BUTT", 0, palette)?.width)
      val map = reader.read(GraphicsPart.MAP)
      assertEquals(64, map.sprite("GFX/UNITS_GO/INFL1", 0, palette)?.height)
      // The nontransparent borders identify the exits of each original stone road.
      for (set in 1..3) for (index in 866..876) {
        val road = requireNotNull(map.sprite("GFX/BACKGR$set", index, palette))
        val exits = buildSet {
          for (position in 0..63) {
            if (road.getRGB(position, 0) != 0) add('N')
            if (road.getRGB(63, position) != 0) add('E')
            if (road.getRGB(position, 63) != 0) add('S')
            if (road.getRGB(0, position) != 0) add('W')
          }
        }
        assertEquals(exits, roadEdges(index).toSet(), "Season $set, road $index")
      }
      assertEquals(
        640,
        ClashArtwork.decodePcx(reader.read(GraphicsPart.MENU).bytes("GFX/MENU/MAIN.GFX")).width,
      )
      assertEquals(
        640,
        ClashArtwork.decodePcx(reader.read(GraphicsPart.TITLE).bytes("TITLE.GFX")).width,
      )
    }
    assertTrue(progress.zipWithNext().all { it.first < it.second })
    assertEquals(70, progress.last())
  }
}
