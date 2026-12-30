package com.lis.clash.editor.rmg

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import kotlin.test.*
import org.junit.jupiter.api.io.TempDir

class World200Test {
  @Test
  fun matchesLauncherV4ScenariosIncludingOrientationAndRetrySeeds() {
    // SHA-256 of tools/world200_scenario.py --landscape v4 at clash-hd 3462096c.
    fun compare(seed: Long, envelope: String, facts: String, metadata: String) {
      val world = World200.generate(seed)
      val files = world.scenarioFiles()
      assertEquals(setOf("world.map", "scenario.fac", "scenario.json"), files.keys)
      for ((key, expected) in
        mapOf("world.map" to envelope, "scenario.fac" to facts, "scenario.json" to metadata)) {
        val hash = MessageDigest.getInstance("SHA-256").digest(files.getValue(key))
        assertEquals(expected, HexFormat.of().formatHex(hash), "seed $seed, $key")
      }
    }
    compare(
      0L,
      "fefba3db34876273c4340edda95eee7ebc9752a6bf8dd76a870c414eb0f1238f",
      "7e5f0d5be5a75667b21dc5d69ce14036f448b5503385cb34bddfca776db7a9e1",
      "865a736087fe451f014d89fd7d2b96c762c31c97859e485ca68372d5b35a7d37",
    )
    compare(
      1L,
      "efe1cddd9074a9e6f328b0e96a8bf749546b7997a71c585eeda7a0efa979eb5f",
      "56de94c36d3e43da459c648e2b6255ca796eecdd0f1ac17cca09b9339aa8e0fc",
      "3f9a65e6c51cc1128b148962fbaf3a4ec2910849be67a64344ec2064d2997f9b",
    )
    compare(
      4294967295L,
      "ebe1540b91bf6036b58942daed0fad698c8cb03dc88c37ab1b3c1f732f020888",
      "836bc99471f7a84df7c67eab05a0bbfe7800237f9ee20e300e3f26640e1ff550",
      "e8985940cf252e34e33758d4c69d7f3c847cf39b20b7b8d38edd3037930f7de7",
    )
    compare(
      123456789L,
      "2cf2c7b6c002fb2671c4b091d0461827c45a83cc3e17b7583741956e367ed874",
      "f7b1e51278f2f47c0309bbbf9d1baf6b798294e61a25818034a19312420836ef",
      "cc4f7e42f1c16554a8aae7ce7939334eb5bad314123651b1043d5856320eb7e6",
    )
    compare(
      2147483648L,
      "807b4feb95867f167b459268623eddd34faa7a6c53112a390171a31cbef010d0",
      "68107f1e4ece00e71dcfb3126b349c2bfe8e91704df9d76646f3c17c217e4632",
      "596ef6b90fc4b5ff8df6bb21298b0e258f18fdad6c0d326861e68c347cc40d55",
    )
  }

  @Test
  fun mapPlanesAreXMajorAndSiteFactsAreXY() {
    val world = World200.generate(0)
    val map = world.map
    val files = world.scenarioFiles()
    val data = ByteBuffer.wrap(files.getValue("world.map")).order(ByteOrder.LITTLE_ENDIAN)
    assertEquals(280001, data.capacity())
    assertEquals(200, map.size)
    assertEquals(34328, map.connectedLandCells)
    assertEquals(2, map.starts.size)
    assertTrue(map.starts.first().player.human)
    assertFalse(map.starts.last().player.human)
    assertEquals(listOf(Place(54, 66), Place(144, 132)), map.starts.map { it.at })
    assertEquals(4, map.bridgeCount)
    assertEquals(8, map.armies.size)
    assertEquals(12, map.sites.size)
    assertTrue(map.treasures.isNotEmpty())
    for (layer in listOf(map::terrain, map::overlay, map::road)) {
      for (x in 0..199) for (y in 0..199) assertEquals(
        layer(y * 200 + x),
        data.short.toInt() and 65535,
      )
    }
    while (data.hasRemaining()) assertEquals(0, data.get().toInt())
    val fac = files.getValue("scenario.fac").decodeToString().lines()
    for (site in map.sites) {
      assertTrue("(zamek_place ${site.column} ${site.row})" in fac)
      assertTrue(site.opposite(200, 2) in map.sites)
    }
    for (i in map.cells) assertEquals(map.travelCost(i), map.travelCost(39999 - i))
    for (army in map.armies.take(4)) {
      assertTrue(army.copy(owner = 1, at = army.at.opposite(200)) in map.armies)
    }
  }

  @Test
  fun rejectsInvalidSeedsWithoutTruncation() {
    for (seed in listOf(-1L, 4294967296L, Long.MAX_VALUE)) assertFailsWith<
      IllegalArgumentException,
    > {
      World200.generate(seed)
    }
  }

  @Test
  fun exportFailuresReleaseEmptyFoldersAndPreservePartialWork(@TempDir parent: Path) {
    val path = parent.resolve("try-again")
    val problem = java.io.IOException("No save-slot lock available")
    val reported =
      assertFailsWith<java.io.IOException> { writeScenarioDirectory(path, 42) { throw problem } }
    assertSame(problem, reported)
    assertTrue(Files.notExists(path))
    val marker = path.resolve("pending")
    assertFailsWith<java.io.IOException> {
      writeScenarioDirectory(path, 42) {
        Files.writeString(marker, "keep")
        throw java.io.IOException("Interrupted after writing")
      }
    }
    assertEquals("keep", Files.readString(marker))
    assertFailsWith<FileAlreadyExistsException> {
      writeScenarioDirectory(path, 42) { error("must not reach the writer") }
    }
    assertEquals("keep", Files.readString(marker))
  }

  @Test
  fun exportsOnlyIntoANewDirectory(@TempDir parent: Path) {
    val world = World200.generate(42)
    val path = parent.resolve("world")
    assertEquals(path, world.export(path))
    for ((name, data) in world.scenarioFiles()) assertContentEquals(
      data,
      Files.readAllBytes(path.resolve(name)),
    )
    val existing = path.resolve("scenario.fac")
    Files.writeString(existing, "my changes")
    assertFailsWith<FileAlreadyExistsException> { world.export(path) }
    assertEquals("my changes", Files.readString(existing))
  }
}
