package com.lis.clash.mcp

import com.lis.clash.editor.rmg.*
import java.nio.file.Path
import kotlin.random.Random

/**
 * Generate in memory by default. No input save, existing directory or in-place write is accepted.
 */
internal object RandomMapTool {
  const val NAME = "map_generate"

  private fun choice(values: List<Enum<*>>) =
    mapOf("type" to "string", "enum" to values.map { it.name.lowercase() })

  private fun count(minimum: Int, maximum: Long) =
    mapOf("type" to "integer", "minimum" to minimum, "maximum" to maximum)

  private val classic =
    linkedMapOf(
      "layout" to choice(Layout.entries),
      "players" to count(2, 5),
      "humans" to count(1, 5),
      "climate" to choice(Climate.entries),
      "richness" to choice(Richness.entries),
      "forces" to choice(Forces.entries),
      "wardens" to choice(Wardens.entries),
      "roads" to mapOf("type" to "boolean"),
      "towers" to mapOf("type" to "boolean"),
      "traps" to mapOf("type" to "boolean"),
    )
  private val common =
    linkedMapOf(
      "size" to
        mapOf(
          "type" to "integer",
          "enum" to listOf(100, 200),
          "description" to "100 for Classic (default) or 200 for Clash HD World200 v4.",
        ),
      "seed" to count(0, 0xffffffffL) + ("description" to "Omit for a new random seed."),
      "outputDirectory" to
        mapOf(
          "type" to "string",
          "description" to "Optional new folder under an existing directory. Omit for a preview.",
        ),
    )
  private val fields =
    common +
      classic +
      mapOf(
        "settingsCode" to
          mapOf(
            "type" to "string",
            "description" to "Classic Copy settings code. Replaces seed and all Classic options.",
          ),
        "name" to
          mapOf(
            "type" to "string",
            "minLength" to 1,
            "maxLength" to 15,
            "description" to "Optional Classic scenario name.",
          ),
      )

  val definition =
    ToolDefinition(
      NAME,
      "Generate a random Clash map",
      "Preview a seed or create a fresh Classic 0.dat and 0.fac pair or a World200 folder. For size 200 only seed and outputDirectory are configurable.",
      linkedMapOf("type" to "object", "properties" to fields, "additionalProperties" to false),
    )

  fun generate(args: Map<String, Any?>): Map<String, Any?> {
    for ((key, value) in args) {
      require(key in fields) { "Unknown map option '$key'" }
      require(value != null) { "Omit '$key' instead of passing null" }
    }
    val size = args.number("size", 100)
    require(size == 100L || size == 200L) { "Choose size 100 or 200" }
    val directory =
      args.string("outputDirectory")?.let {
        require(it.isNotBlank()) { "Choose a new output directory" }
        Path.of(it)
      }
    val hd = size == 200L
    val plan: RandomMapPlan?
    val seed: Long
    if (hd) {
      require(args.keys.all { it in common }) {
        "World200 v4 only accepts size, seed and outputDirectory"
      }
      seed = args.seed()
      plan = null
    } else {
      plan = args.plan()
      seed = plan.seed
    }
    val world = if (hd) World200.generate(seed) else null
    val scenario = plan?.generate()
    val map = world?.map ?: checkNotNull(scenario).map
    val name = args.string("name")?.trim() ?: "Map $seed"
    // Materialize the same validated pair even on a preview, including name encoding checks.
    if (directory == null) scenario?.create(name)
    val result =
      linkedMapOf<String, Any?>(
        "size" to map.size,
        "seed" to seed,
        "generator" to (if (hd) World200.REVISION else "RMG1"),
        "starts" to
          map.starts.mapIndexed { slot, start ->
            mapOf(
              "player" to slot,
              "name" to start.player.name,
              "human" to start.player.human,
              "row" to start.at.row,
              "column" to start.at.column,
              "garrison" to start.garrison,
              "armies" to
                map.armies
                  .filter { it.owner == slot }
                  .map {
                    mapOf("row" to it.at.row, "column" to it.at.column, "units" to it.units)
                  },
            )
          },
        "counts" to
          linkedMapOf(
            "castles" to map.starts.size,
            "armies" to map.armies.size,
            "watchtowers" to map.towers.size,
            "traps" to map.traps.size,
            "foundations" to map.sites.size,
            "temples" to map.temples.size,
            "treasures" to map.treasures.size,
            "bridges" to map.bridgeCount,
            "roadCells" to map.roadCells,
            "connectedLandCells" to map.connectedLandCells,
          ),
      )
    if (plan != null) {
      result["settingsCode"] = plan.code()
      result["name"] = name
    }
    if (directory != null) {
      val output = world?.export(directory) ?: checkNotNull(scenario).export(directory, name)
      result["outputDirectory"] = output.toString()
      result["files"] =
        if (hd) listOf("world.map", "scenario.fac", "scenario.json") else listOf("0.dat", "0.fac")
    }
    return result
  }

  private fun Map<String, Any?>.seed(): Long =
    if ("seed" in this)
      number("seed", 0).also {
        require(it in 0..0xffffffffL) { "Seed must be between 0 and 4294967295" }
      }
    else Random.nextLong(1L shl 32)

  private fun Map<String, Any?>.plan(): RandomMapPlan {
    string("settingsCode")?.let { code ->
      require("seed" !in this && keys.none { it in classic }) {
        "Use settingsCode without a seed or Classic options"
      }
      return requireNotNull(RandomMapPlan.fromCode(code)) { "Invalid Classic map settings" }
    }
    val defaults = RandomMapPlan(seed())
    return defaults.copy(
      layout = choice("layout", defaults.layout),
      players = count("players", defaults.players),
      humans = count("humans", defaults.humans),
      climate = choice("climate", defaults.climate),
      richness = choice("richness", defaults.richness),
      forces = choice("forces", defaults.forces),
      wardens = choice("wardens", defaults.wardens),
      roads = flag("roads", defaults.roads),
      towers = flag("towers", defaults.towers),
      traps = flag("traps", defaults.traps),
    )
  }

  private fun Map<String, Any?>.string(key: String) =
    if (key !in this) null
    else this[key] as? String ?: throw IllegalArgumentException("Expected text for '$key'")

  private inline fun <reified T : Enum<T>> Map<String, Any?>.choice(key: String, default: T): T {
    val value = string(key) ?: return default
    return enumValues<T>().firstOrNull { it.name.lowercase() == value }
      ?: throw IllegalArgumentException("Invalid '$key' option")
  }

  private fun Map<String, Any?>.flag(key: String, default: Boolean) =
    if (key !in this) default
    else this[key] as? Boolean ?: throw IllegalArgumentException("Expected a boolean for '$key'")

  private fun Map<String, Any?>.number(key: String, default: Long): Long {
    val value = this[key] ?: return default
    val number =
      try {
        (value as? Number)?.toString()?.toBigDecimalOrNull()?.longValueExact()
      } catch (_: ArithmeticException) {
        null
      }
    return requireNotNull(number) { "Expected a whole number for '$key'" }
  }

  private fun Map<String, Any?>.count(key: String, default: Int): Int {
    val n = number(key, default.toLong())
    require(n in 1..5) { "Invalid player count for '$key'" }
    return n.toInt()
  }
}
