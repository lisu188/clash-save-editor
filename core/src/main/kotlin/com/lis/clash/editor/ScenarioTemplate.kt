package com.lis.clash.editor

import com.lis.clash.toIndex

enum class ScenarioTemplate(val title: String) {
  DUEL("Two players"),
  CORNERS("Four corners"),
  MIRRORED("Mirror match"),
  CUSTOM("Custom starts"),
}

data class StartingSide(
  val name: String,
  val human: Boolean = true,
  val unitType: Int = 1,
  val castleType: Int = 2,
  val treasury: Long = 200,
  val population: Int = 100,
)

data class ScenarioPlan(
  val name: String,
  val template: ScenarioTemplate,
  val columns: Int,
  val rows: Int,
  val players: List<StartingSide>,
  val roads: Boolean = true,
  val sand: Boolean = false,
) {
  /**
   * Rows run down the screen and columns run across it. Templates start from an unused slot table.
   */
  fun create(): SaveDocument {
    require(columns in 16..100 && rows in 16..100) {
      "Starting layouts need 16–100 columns and rows"
    }
    val n = players.size
    require(
      when (template) {
        ScenarioTemplate.CUSTOM -> n in 2..5
        ScenarioTemplate.CORNERS -> n == 4
        else -> n == 2
      },
    ) {
      "Choose the number of players for this layout"
    }
    require(players.any { it.human }) { "At least one player must be human" }
    require(name.isNotBlank() && players.none { it.name.isBlank() }) {
      "Enter a scenario name and a name for every player"
    }
    if (template == ScenarioTemplate.MIRRORED)
      require(players.map { it.copy(name = "", human = true) }.distinct().size == 1) {
        "Mirror match needs identical starting forces and resources"
      }
    val doc = SaveDocument.newScenario(name)
    val commands = mutableListOf<EditCommand>()
    players.forEachIndexed { i, p ->
      require(p.unitType in 0..34 && p.castleType in 1..2) {
        "Choose a starting unit and fortress or castle"
      }
      require(p.treasury in 0..4294967295L && p.population in 0..4095) {
        "Treasury must be 0–4294967295 and population 0–4095"
      }
      commands += EditCommand.ConfigurePlayer(i, true, p.human, name = p.name)
    }
    if (columns != 100 || rows != 100) commands += EditCommand.ResizeMap(columns, rows)
    if (sand)
      commands +=
        EditCommand.PaintTiles(
          (0 until rows).flatMap { r -> (0 until columns).map { c -> toIndex(r, c) } },
          terrain = 4,
        )
    if (roads) commands += roadNetwork()
    // Equivalent spaces at opposite edges, leaving two clear cells behind each stronghold.
    val upper = 2
    val lower = rows - 4
    val west = 2
    val east = columns - 4
    val mid = (rows - 2) / 2
    val points =
      if (template == ScenarioTemplate.MIRRORED) listOf(mid to west, mid to east)
      else
        listOf(upper to west, lower to east, upper to east, lower to west, mid to (columns - 2) / 2)
    val first = players.indexOfFirst { it.human }
    players.forEachIndexed { i, p ->
      val (row, col) = points[i]
      val castle = RecordId(RecordKind.BUILDING, i)
      val outer = if (col == west) col + 2 else col - 1
      val line = if (row == lower) row else row + 1
      commands += EditCommand.CreateBuilding(row, col, i, p.castleType, p.name)
      commands += EditCommand.CreateArmy(line, outer, i, p.unitType)
      // The original 640 × 480 game shows nine columns by seven rows.
      // Its "next army" action centers the selected army and clamps to the map edges.
      val cameraLeft = (outer - 4).coerceIn(0, columns - 9).toString()
      val cameraTop = (line - 3).coerceIn(0, rows - 7).toString()
      val player = RecordId(RecordKind.PLAYER, i)
      commands += EditCommand.SetProperty(player, "cameraLeft", cameraLeft)
      commands += EditCommand.SetProperty(player, "cameraTop", cameraTop)
      if (i == first) {
        val save = RecordId(RecordKind.SAVE)
        commands += EditCommand.SetProperty(save, "mapViewLeft", cameraLeft)
        commands += EditCommand.SetProperty(save, "mapViewTop", cameraTop)
      }
      val stock = if (p.human) 200L else 300L
      val population = if (p.castleType == 1) 0 else if (p.human) 100 else 250
      if (p.treasury != stock)
        commands += EditCommand.SetProperty(castle, "storedMoney", p.treasury.toString())
      if (p.population != population)
        commands += EditCommand.SetProperty(castle, "peasantCount", p.population.toString())
    }
    commands += EditCommand.TurnPlayers(first, first)
    doc.executeAll(commands, "Create ${template.title} · $columns × $rows")
    val errors = doc.validate(true).filter { it.severity == IssueSeverity.ERROR }
    require(errors.isEmpty()) { errors.joinToString("\n") { it.message } }
    return doc
  }

  private fun roadNetwork(): List<EditCommand> {
    val roads = linkedMapOf<Int, Int>()
    fun road(row: Int, col: Int, id: Int) {
      roads[toIndex(row, col)] = id
    }
    if (template == ScenarioTemplate.MIRRORED) {
      for (col in 4 until columns - 4) road(rows / 2, col, 867)
    } else {
      val top = 3
      val bottom = rows - 4
      val left = 4
      val right = columns - 5
      for (col in left..right) {
        road(top, col, 867)
        road(bottom, col, 867)
      }
      for (row in top..bottom) {
        road(row, left, 866)
        road(row, right, 866)
      }
      road(top, left, 868)
      road(top, right, 870)
      road(bottom, left, 874)
      road(bottom, right, 876)
      if (template == ScenarioTemplate.CUSTOM && players.size == 5) {
        for (col in left + 1 until (columns - 2) / 2) road(rows / 2, col, 867)
        road(rows / 2, left, 871)
      }
    }
    return roads.entries.groupBy({ it.value }, { it.key }).map { (id, slots) ->
      EditCommand.PaintTiles(slots, road = id)
    }
  }
}
