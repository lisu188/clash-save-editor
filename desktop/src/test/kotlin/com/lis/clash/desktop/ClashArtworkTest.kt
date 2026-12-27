package com.lis.clash.desktop

import com.lis.clash.editor.TileEditingPolicy
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.*
import org.junit.jupiter.api.io.TempDir

class ClashArtworkTest {
  @Test
  fun readsOnlyKnownFilesAndToleratesAnIncompleteExport(@TempDir temp: Path) {
    val root = Files.createDirectories(temp.resolve("DATA/output"))
    fun sprite(section: String, name: String, index: Int, width: Int = 64) {
      val folder = Files.createDirectories(root.resolve("$section/${name}_S32"))
      val img = BufferedImage(width, 64, BufferedImage.TYPE_INT_ARGB)
      img.setRGB(1, 1, 0xFF112233.toInt())
      ImageIO.write(img, "png", folder.resolve("${name}_S32_$index.png").toFile())
    }
    assertNull(ClashArtwork.locate(temp))
    sprite("normal", "BACKGR1", 0)
    sprite("normal", "BACKGR1", 1, 63)
    sprite("normal", "BACKGR1", 4)
    sprite("normal", "INFL1", 0)
    sprite("minimum", "INFL1_I", 0, 32)
    sprite("minimum", "BUILDIN1", 239)
    Files.writeString(root.resolve("normal/BACKGR1_S32/BACKGR1_S32_2.png"), "invalid".repeat(12))
    val art = ClashArtwork.load(temp)
    assertEquals(root, art.directory)
    assertEquals(setOf(0, 4), art.tiles.keys)
    assertEquals(32, art.portrait(0, 1)?.width)
    assertEquals(64, art.figure(0, 1)?.width)
    assertNull(art.figure(1, 1))
    assertNull(art.building(0, 2, 0, 1))
    assertNotNull(art.building(0, 2, 1, 0))
    assertNull(art.building(0, 3, 0, 0))
    assertNull(art.title)
    assertFailsWith<IllegalArgumentException> { ClashArtwork.load(temp.resolve("DATA"), 2) }
    assertEquals(
      "invalid".repeat(12),
      Files.readString(root.resolve("normal/BACKGR1_S32/BACKGR1_S32_2.png")),
    )
  }

  @Test
  fun pcxRespectsRlePaletteAndPaddingWithoutReadingPastThePixelData() {
    val pixels = byteArrayOf(0xC3.toByte(), 1, 0, 2, 1, 2, 0)
    val raw = ByteArray(128 + pixels.size + 769)
    raw[0] = 10
    raw[2] = 1
    raw[3] = 8
    raw[8] = 2
    raw[10] = 1
    raw[65] = 1
    raw[66] = 4
    pixels.copyInto(raw, 128)
    val base = 128 + pixels.size
    raw[base] = 12
    raw[base + 4] = 127
    raw[base + 8] = 100
    val image = ClashArtwork.decodePcx(raw)
    assertEquals(3, image.width)
    assertEquals(2, image.height)
    assertEquals(0xFF7F0000.toInt(), image.getRGB(2, 0))
    assertEquals(0xFF006400.toInt(), image.getRGB(0, 1))
    assertEquals(0xFF7F0000.toInt(), image.getRGB(1, 1))
    raw[128] = 0xFF.toByte()
    assertFailsWith<IllegalArgumentException> { ClashArtwork.decodePcx(raw) }
    raw[128] = 0xC0.toByte()
    assertFailsWith<IllegalArgumentException> { ClashArtwork.decodePcx(raw) }
    assertFailsWith<IllegalArgumentException> { ClashArtwork.decodePcx(ByteArray(1)) }
  }

  @Test
  @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named = "clash.art.dir", matches = ".+")
  fun inspectConfiguredLocalArtworkWhenRequested() {
    val directory = Path.of(System.getProperty("clash.art.dir"))
    for (set in 1..3) {
      val art = ClashArtwork.load(directory, set)
      // Some indexes in the winter/autumn exports are tiny placeholders.
      val writable =
        TileEditingPolicy.terrainIds + TileEditingPolicy.overlayIds + TileEditingPolicy.roadIds -
          65535
      assertTrue(art.tiles.keys.containsAll(writable), "Missing paintable terrain in set $set")
      assertEquals(640, art.title?.width)
      assertEquals(640, art.backdrop?.width)
      assertEquals(5, art.flags.size)
      assertEquals(5, art.navigation.size)
      for (owner in 0..4) {
        assertNotNull(art.figure(owner, 1))
        assertNotNull(art.portrait(owner, 1))
        for (row in 0..1) for (col in 0..1) assertNotNull(art.building(owner, 2, row, col))
      }
      println("Artwork set $set loaded ${art.tiles.size} tiles")
    }
  }
}
