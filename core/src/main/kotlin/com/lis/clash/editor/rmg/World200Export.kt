// World200 v4 compatibility. Derived from the original map generator in lisu188/clash-hd.
// Copyright (c) 2026 Andrzej Lis. MIT, see META-INF/clash-hd-LICENSE.txt.
package com.lis.clash.editor.rmg

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.util.HexFormat

/** The three World200 scenario inputs. The HD launcher plays a seed, not this directory. */
fun World200.scenarioFiles(): Map<String, ByteArray> {
  val data = ByteBuffer.allocate(280001).order(ByteOrder.LITTLE_ENDIAN)
  // Native MAP stores three X-major WORD planes, one zero trap plane and a zero theme byte.
  for (layer in listOf(map::terrain, map::overlay, map::road)) {
    for (x in 0 until map.size) for (y in 0 until map.size) {
      data.putShort(layer(y * map.size + x).toShort())
    }
  }
  val facts = buildString {
    appendLine("(initial-fact)")
    appendLine("(misja -1)")
    map.starts.forEachIndexed { id, castle ->
      val ai = if (castle.player.human) 0 else 1
      appendLine("(gameinfo gracz $id komputer $ai inteligencja 1 chrzesc 1)")
    }
    for (id in map.starts.indices) appendLine("(zbudowano zamek $id)")
    for (site in map.sites) appendLine("(zamek_place ${site.column} ${site.row})")
  }
    .toByteArray(Charsets.US_ASCII)
  val files = linkedMapOf("world.map" to data.array(), "scenario.fac" to facts)
  files["scenario.json"] = manifest(files).toByteArray(Charsets.UTF_8)
  return files
}

private fun World200.manifest(files: Map<String, ByteArray>): String {
  val settings =
    mapOf(
      "generator_revision" to World200.REVISION,
      "seed" to map.seed,
      "width" to map.size,
      "height" to map.size,
    )
  val validation =
    settings +
      mapOf(
        "active_players" to map.starts.size,
        "army_count" to map.armies.size,
        "building_count" to map.starts.size,
        "castle_site_count" to map.sites.size,
        "connected_land_cells" to map.connectedLandCells,
        "mirrored_topology" to true,
        "equal_starting_assets" to true,
        "structural_validation" to true,
        "native_playable" to false,
        "runtime_acceptance" to false,
        "native_path_costs_verified" to false,
        "native_initialization_required" to true,
      )
  val document =
    settings +
      mapOf(
        "schema" to "clash95_world200_scenario_v2",
        "theme" to 0,
        "coordinate_order" to "row,column",
        "public_axes" to mapOf("row" to "y", "column" to "x"),
        "public_layer_order" to "row-major",
        "native_map_order" to "x-major",
        "native_map_stride_cells" to map.size,
        "native_fac_coordinate_order" to "x,y",
        "players" to
          List(5) { id ->
            val player = map.starts.getOrNull(id)?.player
            mapOf(
              "id" to id,
              "active" to (player != null),
              "name" to (player?.name ?: "Closed ${id+1}"),
              "human" to (player?.human == true),
              "intelligence" to 1,
              "religion" to 1,
            )
          },
        "buildings" to
          map.starts.mapIndexed { id, castle ->
            mapOf(
              "id" to id,
              "owner" to id,
              "row" to castle.at.row,
              "column" to castle.at.column,
              "kind" to castle.player.castleType,
              "gold" to castle.player.treasury,
              "peasants" to castle.player.population,
              "garrison" to castle.garrison,
            )
          },
        "armies" to
          map.armies.mapIndexed { id, group ->
            mapOf(
              "id" to id,
              "owner" to group.owner,
              "row" to group.at.row,
              "column" to group.at.column,
              "units" to group.units,
            )
          },
        "castle_sites" to map.sites.map { listOf(it.row, it.column) },
        "files" to
          files.mapValues { (_, bytes) ->
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
            mapOf("bytes" to bytes.size, "sha256" to HexFormat.of().formatHex(hash))
          },
        "validation" to validation,
        "native_candidate_available" to false,
        "required_native_work" to
          listOf(
            "expanded storage and native consumer adapters",
            "native scenario initialization and rules handles",
            "native movement, minimap and persistence integration",
            "candidate-specific runtime validation",
          ),
      )
  return scenarioJson(document) + "\n"
}

// Only the fixed ASCII schema above. Match the launcher's reference tool, including whitespace.
private fun scenarioJson(value: Any?, indent: String = ""): String {
  val next = "$indent  "
  return when (value) {
    is Boolean,
    is Long,
    is Int -> value.toString()
    is String -> {
      require(value.all { it in ' '..'~' && it != '"' && it != '\\' })
      "\"$value\""
    }
    is List<*> ->
      value.joinToString(",\n$next", "[\n$next", "\n$indent]") { scenarioJson(it, next) }
    is Map<*, *> ->
      value.entries
        .sortedBy { it.key as String }
        .joinToString(",\n$next", "{\n$next", "\n$indent}") {
          scenarioJson(it.key) + ": " + scenarioJson(it.value, next)
        }
    else -> error("Invalid World200 manifest value")
  }
}

/** Publish only to a new directory. No existing save, project or HD scenario can be replaced. */
fun World200.export(directory: Path): Path {
  val target = directory.toAbsolutePath().normalize()
  val parent = requireNotNull(target.parent)
  for (path in generateSequence(parent) { it.parent }) {
    val attrs = Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
    require(attrs.isDirectory && !attrs.isSymbolicLink && !attrs.isOther) {
      "Choose an ordinary local folder"
    }
  }
  val files = scenarioFiles()
  val store = Files.getFileStore(parent)
  require(store.usableSpace - files.values.sumOf { it.size } - 65536L > store.totalSpace / 10) {
    "The export would leave less than 10% free space"
  }
  Files.createDirectory(target)
  val created = mutableListOf<Path>()
  try {
    for ((name, bytes) in files) {
      val file = target.resolve(name)
      FileChannel.open(file, CREATE_NEW, WRITE).use { channel ->
        created.add(file)
        val buffer = ByteBuffer.wrap(bytes)
        while (buffer.hasRemaining()) channel.write(buffer)
        channel.force(true)
      }
    }
  } catch (failure: Exception) {
    for (path in created.asReversed() + listOf(target)) {
      runCatching { Files.deleteIfExists(path) }.onFailure { failure.addSuppressed(it) }
    }
    throw failure
  }
  return target
}
