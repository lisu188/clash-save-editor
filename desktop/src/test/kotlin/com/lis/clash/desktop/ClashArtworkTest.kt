package com.lis.clash.desktop

import com.lis.clash.editor.TileEditingPolicy
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.*
import org.junit.jupiter.api.io.TempDir

class ClashArtworkTest {
  @Test
  fun changingSeasonsDuringOneTimeLaunchPreservesTheRememberedInstaller(@TempDir temp: Path) {
    val old = temp.resolve("default.exe").toString()
    val current = temp.resolve("session.exe")
    assertEquals(old, installerPreference(old, current, remember = false, selectingFile = false))
    assertEquals(old, installerPreference(old, current, remember = true, selectingFile = false))
    assertNull(installerPreference(null, current, remember = false, selectingFile = false))
    assertEquals(
      current.toString(),
      installerPreference(old, current, remember = true, selectingFile = true),
    )
    assertNull(installerPreference(old, current, remember = false, selectingFile = true))
  }

  @Test
  fun aFolderOfExportsCannotReplaceTheInstaller(@TempDir temp: Path) {
    val folder = Files.createDirectories(temp.resolve("DATA/output/normal/BACKGR1_S32"))
    Files.writeString(folder.resolve("BACKGR1_S32_0.png"), "placeholder")
    for (path in listOf(temp, temp.resolve("DATA"), temp.resolve("DATA/output"), folder)) {
      assertFailsWith<IllegalArgumentException> { ClashArtwork.load(path) }
    }
    assertFailsWith<IllegalArgumentException> {
      ClashArtwork.load(temp.resolve(GogGraphics.INSTALLER_NAME))
    }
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
  @org.junit.jupiter.api.condition.EnabledIfSystemProperty(
    named = "clash.gog.installer",
    matches = ".+",
  )
  fun inspectConfiguredLocalArtworkWhenRequested() {
    val installer = Path.of(System.getProperty("clash.gog.installer"))
    for (set in 1..3) {
      val art = ClashArtwork.load(installer, set)
      assertEquals(installer.toAbsolutePath().normalize(), art.installer)
      assertEquals(listOf(959, 865, 920)[set - 1], art.tiles.size)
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
