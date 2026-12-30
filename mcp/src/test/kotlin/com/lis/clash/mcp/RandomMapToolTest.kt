package com.lis.clash.mcp

import com.lis.clash.editor.SaveSlotIO
import com.lis.clash.editor.rmg.*
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.*
import org.junit.jupiter.api.io.TempDir

class RandomMapToolTest {
  private val tools = SaveMcpTools()

  private fun generate(args: Map<String, Any?>): Map<*, *> {
    val result = tools.call("map_generate", args)
    assertFalse(result.isError, result.text)
    return result.structuredContent as Map<*, *>
  }

  @Test
  fun aPreviewCanBeReplayedAndExportedWithTheDesktopSettings(@TempDir root: Path) {
    val target = root.resolve("classic")
    val options =
      mapOf(
        "size" to 100,
        "seed" to 4294967295L,
        "layout" to "ring",
        "players" to 3,
        "humans" to 2,
        "climate" to "lakeland",
        "richness" to "rich",
        "forces" to "militia",
        "wardens" to "monsters",
        "roads" to false,
        "towers" to false,
        "traps" to true,
      )
    val preview = generate(options)
    val plan =
      RandomMapPlan(
        4294967295L,
        Layout.RING,
        3,
        2,
        Climate.LAKELAND,
        Richness.RICH,
        Forces.MILITIA,
        Wardens.MONSTERS,
        false,
        false,
        true,
      )
    assertEquals(plan.code(), preview["settingsCode"])
    assertNull(preview["files"])
    assertFalse(Files.exists(target))
    assertEquals(4, (preview["starts"] as List<*>).size)
    val counts = preview["counts"] as Map<*, *>
    assertEquals(0, counts["watchtowers"])
    assertEquals(0, counts["roadCells"])
    assertEquals(3, counts["traps"])
    val args =
      mapOf(
        "settingsCode" to preview["settingsCode"],
        "outputDirectory" to target.toString(),
        "name" to "Map test",
      )
    val saved = generate(args)
    assertEquals(preview["starts"], saved["starts"])
    assertEquals(preview["counts"], saved["counts"])
    val expected = plan.generate().create("Map test")
    val loaded = SaveSlotIO.load(target.resolve("0.dat"))
    assertContentEquals(expected.datBytes(), loaded.datBytes())
    assertContentEquals(expected.facBytes(), loaded.facBytes())
    assertTrue(loaded.validate(true).isEmpty())
    assertTrue(tools.call("map_generate", args + ("name" to "Changed")).isError)
    assertContentEquals(expected.datBytes(), Files.readAllBytes(target.resolve("0.dat")))
  }

  @Test
  fun world200ExportsUseTheFullUnsignedRangeAndRejectClassicFlags(@TempDir root: Path) {
    val target = root.resolve("hd")
    val args = mapOf("size" to 200, "seed" to 4294967295L, "outputDirectory" to target.toString())
    val saved = generate(args)
    assertEquals(World200.REVISION, saved["generator"])
    assertEquals(4, (saved["counts"] as Map<*, *>)["bridges"])
    assertNull(saved["settingsCode"])
    assertTrue(tools.call("map_generate", args + ("seed" to 0)).isError)
    for ((name, bytes) in World200.generate(4294967295L).scenarioFiles()) {
      assertContentEquals(bytes, Files.readAllBytes(target.resolve(name)))
    }
  }

  @Test
  fun invalidSettingsAndPartialRequestsNeverWriteFiles(@TempDir root: Path) {
    val target = root.resolve("blocked")
    for (args in
      listOf(
        mapOf("size" to 101),
        mapOf("size" to 200, "roads" to false),
        mapOf("size" to 200, "name" to "Classic"),
        mapOf("overwrite" to true),
        mapOf("name" to " "),
        mapOf("name" to "sixteen letters!"),
        mapOf("layout" to "river_duel", "players" to 3),
        mapOf("wardens" to "heavy", "players" to 5),
        mapOf("players" to 4294967298L),
        mapOf("players" to "2"),
        mapOf("layout" to "bad"),
        mapOf("traps" to 1),
        mapOf("seed" to -1),
        mapOf("seed" to 4294967296L),
        mapOf("seed" to null),
        mapOf("seed" to 1.125.toBigDecimal()),
        mapOf("settingsCode" to "RMG1/42"),
        mapOf("settingsCode" to RandomMapPlan(42).code(), "seed" to 42),
      )) {
      val result = tools.call("map_generate", args + ("outputDirectory" to target.toString()))
      assertTrue(result.isError, args.toString())
      assertFalse(Files.exists(target))
    }
    val fresh = generate(emptyMap())
    assertTrue(fresh["seed"] as Long in 0..0xffffffffL)
    assertEquals(100, fresh["size"])
    assertEquals(fresh, generate(mapOf("settingsCode" to fresh["settingsCode"])))
  }
}
