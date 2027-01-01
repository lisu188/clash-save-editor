package com.lis.clash.desktop

import com.lis.clash.editor.rmg.ClassicMap
import com.lis.clash.editor.rmg.GeneratedMap
import com.lis.clash.editor.rmg.Place
import com.lis.clash.editor.rmg.ZoneKind

/** The map stays the same size while the pointer moves between empty cells and large armies. */
internal data class PreviewInfo(val title: String, val detail: String)

internal fun Place.covers(at: Place) = at.row - row in 0..1 && at.column - column in 0..1

internal fun RandomPreview.inspect(
  at: Place?,
  layer: PreviewLayer,
  language: UiLanguage,
): PreviewInfo {
  val controls = language.text("Click to zoom · Drag to pan · Double-click to fit")
  if (at == null) {
    val hint =
      when (layer) {
        PreviewLayer.ZONES -> "Point to a zone to count its treasures and sites."
        PreviewLayer.OBJECTS -> "Point to a marker to identify the object or army."
        PreviewLayer.TERRAIN -> "Use the flag to visit each starting castle."
      }
    return PreviewInfo(controls, language.text(hint))
  }
  val (y, x) = at
  val i = at.index(map.size)
  val region = classic?.let { it.zones[it.zoneAt(i)] }
  val kind =
    when (region?.kind) {
      ZoneKind.HOME -> "Home"
      ZoneKind.EXPANSION -> "Expansion"
      ZoneKind.FRONTIER -> "Frontier"
      ZoneKind.CENTER -> "Center"
      null -> null
    }
  fun title(label: String) =
    listOfNotNull("X $x   Y $y", label, kind?.let(language::text)).joinToString(" · ")
  val castle = map.starts.find { it.at.covers(at) }
  val army = map.armies.find { it.at == at }
  return when {
    castle != null ->
      PreviewInfo(
        title(castle.player.name + " · " + language.text("Castle")),
        language.text("Garrison") + " · " + language.roster(castle.garrison),
      )
    army != null ->
      PreviewInfo(
        title(map.starts[army.owner].player.name + " · " + language.text("Army")),
        language.roster(army.units),
      )
    else ->
      PreviewInfo(
        title(map.cellLabel(at, language)),
        if (layer == PreviewLayer.ZONES && classic != null) classic.zoneSummary(i, language)
        else controls,
      )
  }
}

/** Counts retain the first occurrence of each type. The original slot order is untouched. */
private fun UiLanguage.roster(units: List<Int>): String =
  units
    .groupingBy { it }
    .eachCount()
    .entries
    .joinToString { (type, count) ->
      if (count == 1) unit(type) else "$count × ${unit(type)}"
    }

private fun GeneratedMap.cellLabel(at: Place, language: UiLanguage): String {
  val i = at.index(size)
  val tower = towers.find { it.at == at }
  val trap = traps.find { it.at == at }
  return when {
    tower != null -> starts[tower.owner].player.name + " · " + language.text("Watchtower")
    trap != null -> starts[trap.owner].player.name + " · " + language.text("Trap")
    terrain(i) in 707..714 -> language.text("Castle foundation")
    at in treasures -> language.text("Treasure")
    at in temples -> language.text("Temple")
    road(i) in 877..882 -> language.text("Bridge")
    road(i) != 65535 -> language.text("Road")
    else -> language.text("Terrain") + " " + terrain(i)
  }
}

private fun ClassicMap.zoneSummary(cell: Int, language: UiLanguage): String {
  val id = zoneAt(cell)
  fun count(points: List<Place>) = points.count { zoneAt(it.index(map.size)) == id }
  return listOfNotNull(
      zones[id].player?.let { map.starts[it].player.name },
      "${language.text("Treasures")} ${count(map.treasures)} / ${map.treasures.size}",
      "${language.text("Temples")} ${count(map.temples)}",
      "${language.text("Foundations")} ${count(map.sites)}",
    )
    .joinToString(" · ")
}
