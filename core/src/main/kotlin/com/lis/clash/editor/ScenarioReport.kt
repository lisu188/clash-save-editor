package com.lis.clash.editor

import com.lis.clash.SaveFormat as F

/** Cargo is measured separately because its health byte stores a quantity. */
data class PlayerBalance(
  val player: PlayerSnapshot,
  val armies: Int,
  val buildings: Int,
  val troops: Int,
  val garrison: Int,
  val averageHealth: Int?,
  val averageMorale: Int?,
  val treasury: Long,
  val population: Int,
  val carriedGold: Int,
  val carriedPeasants: Int,
  val roster: Map<Int, Int>,
)

data class ScenarioReport(
  val name: String,
  val columns: Int,
  val rows: Int,
  val turn: Int,
  val mission: Int,
  val datSize: Int,
  val facSize: Int?,
  val factCounts: Map<String, Int>?,
  val players: List<PlayerBalance>,
  val issues: List<ValidationIssue>,
) {
  val errors = issues.count { it.severity == IssueSeverity.ERROR }
  val warnings = issues.size - errors

  fun text(): String = buildString {
    appendLine("$name · $columns × $rows · Turn $turn · Mission $mission")
    appendLine("DAT $datSize B · FAC ${facSize?:"absent"} · $errors errors · $warnings warnings")
    for (side in players) {
      appendLine(
        "#${side.player.id.slot} ${side.player.name} · ${side.armies} armies · ${side.buildings} buildings",
      )
      appendLine(
        "  ${side.troops} field units · ${side.garrison} garrison · HP ${side.averageHealth?:"—"} · morale ${side.averageMorale?:"—"}",
      )
      appendLine(
        "  Treasury ${side.treasury} · population ${side.population} · cargo ${side.carriedGold} gold / ${side.carriedPeasants} peasants",
      )
      appendLine(
        "  Unit type → count · ${side.roster.entries.joinToString { "${it.key} → ${it.value}" }}",
      )
    }
    factCounts?.forEach { (kind, n) -> appendLine("FAC $kind · $n") }
    for (issue in issues) appendLine(
      "${issue.severity} · ${issue.recordId?:"World"} · ${issue.message}",
    )
  }
}

fun SaveDocument.scenarioReport(): ScenarioReport {
  val snapshot = snapshot()
  val dat = datBytes()
  val fac = facBytes()
  val facts = fac?.let {
    runCatching {
      FacDocument.parse(it)
        .forms
        .groupingBy { form -> form.atoms.firstOrNull()?.take(80) ?: "(nested)" }
        .eachCount()
        .toSortedMap()
    }
      .getOrNull()
  }
  val players =
    snapshot.players
      .filter { it.active }
      .map { player ->
        val owned = snapshot.entities.filter { it.owner == player.id.slot }
        val (armies, buildings) = owned.partition { it.id.kind == RecordKind.ARMY }
        val units = owned.flatMap { it.units }
        val combat = units.filterNot { it.type in 31..32 }
        val field = combat.count { it.id.kind == RecordKind.ARMY_UNIT }
        fun EntitySnapshot.base() =
          F.BUILDING_RECORDS_FILE_OFFSET + id.slot * F.BUILDING_RECORD_SIZE
        PlayerBalance(
          player,
          armies.size,
          buildings.size,
          field,
          combat.size - field,
          combat.takeIf { it.isNotEmpty() }?.let { it.sumOf(UnitSnapshot::health) / it.size },
          combat.takeIf { it.isNotEmpty() }?.let { it.sumOf(UnitSnapshot::morale) / it.size },
          buildings.sumOf { dat.int(it.base() + 438).toLong() and 0xffffffffL },
          buildings.sumOf { dat.u16(it.base() + 430) and 4095 },
          units.filter { it.type == 31 }.sumOf(UnitSnapshot::health),
          units.filter { it.type == 32 }.sumOf(UnitSnapshot::health),
          combat.groupingBy(UnitSnapshot::type).eachCount().toSortedMap(),
        )
      }
  return ScenarioReport(
    snapshot.name,
    snapshot.mapWidth,
    snapshot.mapHeight,
    dat.u16(F.GAME_TURN_COUNTER_FILE_OFFSET),
    dat.int(F.ACTIVE_MISSION_FILE_OFFSET),
    dat.size,
    fac?.size,
    facts,
    players,
    validate(true),
  )
}
