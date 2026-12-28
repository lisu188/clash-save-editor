package com.lis.clash.acceptance

import com.lis.clash.editor.*
import java.nio.file.Files
import java.nio.file.Path

/** Reserve the two slots after each fixture for an in-game save and a second save after reload. */
internal fun scenarios(): Map<Int, SaveDocument> {
  val sides = listOf("North", "South", "East", "West", "Center").map { StartingSide(it) }
  val mirror =
    ScenarioPlan("River crossing", ScenarioTemplate.MIRRORED, 40, 24, sides.take(2))
      .create()
      .apply { execute(EditCommand.ResizeMap(100, 100)) }
  val corners =
    ScenarioPlan(
        "Four corners",
        ScenarioTemplate.CORNERS,
        48,
        36,
        sides.take(4).mapIndexed { i, p -> p.copy(treasury = 250L + 25L * i, unitType = 1 + i) },
        sand = true,
      )
      .create()
      .apply { execute(EditCommand.ResizeMap(100, 100)) }
  val hosts = ScenarioPlan("Five houses", ScenarioTemplate.CUSTOM, 100, 100, sides).create()
  for (i in sides.indices) {
    hosts.execute(EditCommand.AddUnit(RecordId(RecordKind.ARMY, i), 2))
    hosts.execute(EditCommand.AddUnit(RecordId(RecordKind.BUILDING, i), 1))
    hosts.execute(EditCommand.BuildingScheme(RecordId(RecordKind.BUILDING, i), 1 + i % 3))
  }
  hosts.execute(EditCommand.CreateArmy(7, 7, 0, 1))
  hosts.execute(EditCommand.CreateArmy(90, 90, 1, 1))
  return linkedMapOf(0 to mirror, 3 to corners, 6 to hosts)
}

internal fun writeMatrix(parent: Path): Path {
  val directory = Files.createTempDirectory(Files.createDirectories(parent), "matrix-")
  println("ACCEPTANCE_MATRIX=$directory")
  for ((slot, doc) in scenarios()) {
    val errors = doc.validate(forExport = true)
    check(errors.isEmpty()) { "Validation failed for $slot: $errors" }
    ProjectIO.save(doc, directory.resolve("$slot.clashproj"))
    val exported = SaveSlotIO.export(doc, directory.resolve("$slot.dat"))
    val copy = SaveSlotIO.load(exported.datPath)
    check(
      copy.datBytes().contentEquals(doc.datBytes()) &&
        copy.facBytes().contentEquals(doc.facBytes()),
    )
    val report = copy.scenarioReport()
    println(
      "slot=$slot name=${report.name} map=${report.columns}x${report.rows} players=${report.players.size} formations=${copy.snapshot().entities.size} VALIDATION=$errors",
    )
  }
  return directory
}

fun main(args: Array<String>) {
  writeMatrix(Path.of(args.single()))
}
