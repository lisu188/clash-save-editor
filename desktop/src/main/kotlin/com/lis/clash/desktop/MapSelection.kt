package com.lis.clash.desktop

import androidx.compose.ui.input.key.*
import com.lis.clash.UnitTypes
import com.lis.clash.editor.*
import com.lis.clash.mapColumn
import com.lis.clash.mapRow

internal class MapPointerIntent {
  var pan = false
  var cancel = false
  var add = false
  var toggle = false
}

internal data class MapRegion(val first: Int, val last: Int) {
  val top = minOf(mapRow(first), mapRow(last))
  val left = minOf(mapColumn(first), mapColumn(last))
  val bottom = maxOf(mapRow(first), mapRow(last))
  val right = maxOf(mapColumn(first), mapColumn(last))
  val rows = bottom - top + 1
  val columns = right - left + 1

  fun intersects(entity: EntitySnapshot): Boolean =
    entity.row <= bottom &&
      entity.column <= right &&
      entity.row + entity.extent > top &&
      entity.column + entity.extent > left
}

internal val EntitySnapshot.extent
  get() = if (id.kind == RecordKind.BUILDING && type in 1..2) 2 else 1

internal fun EditorState.visibleFormations() =
  snapshot.entities.filter {
    (if (it.id.kind == RecordKind.ARMY) showArmies else showBuildings) &&
      (ownerFilter == null || ownerFilter == it.owner)
  }

internal fun EditorState.groupOnMap(): List<EntitySnapshot> {
  val ids = selectedIds
  return visibleFormations().filter { it.id in ids }
}

internal data class PlacementStamp(val owner: Int, val army: Boolean, val type: Int) {
  val name: String
    get() =
      if (army) UnitTypes.metadata(type)?.displayName ?: "Unit $type"
      else listOf("Building", "Fortress", "Castle")[type]

  fun label(language: UiLanguage): String = if (army) language.unit(type) else language.text(name)

  val extent
    get() = if (!army && type in 1..2) 2 else 1

  fun command(slot: Int): EditCommand =
    if (army) EditCommand.CreateArmy(mapRow(slot), mapColumn(slot), owner, type)
    else EditCommand.CreateBuilding(mapRow(slot), mapColumn(slot), owner, type, name)
}

internal data class FormationDrag(val anchor: Int, val entities: List<EntitySnapshot>) {
  fun at(slot: Int): List<EditCommand.Move> {
    val dy = mapRow(slot) - mapRow(anchor)
    val dx = mapColumn(slot) - mapColumn(anchor)
    return entities.map { EditCommand.Move(it.id, it.row + dy, it.column + dx) }
  }
}

internal fun EditorState.drop(drag: FormationDrag, slot: Int?) {
  if (busy || slot == null || slot == drag.anchor) return
  val moves = drag.at(slot)
  val problem = document.placementProblem(moves)
  if (problem != null) {
    notice = problem
    return
  }
  if (
    executeGroup(
      listOf(EditCommand.MoveMany(moves)),
      if (moves.size == 1)
        "Move ${recordLabel(moves.first().id)} to ${moves.first().row},${moves.first().column}"
      else "Move ${moves.size} formations",
    )
  ) {
    selectGroup(moves.map { it.id }.toSet())
  }
}

internal fun EditorState.place(stamp: PlacementStamp, slot: Int) {
  val command = stamp.command(slot)
  val problem = document.creationProblem(command)
  if (problem != null) notice = problem
  else
    execute(command, "Placed ${stamp.name} at ${mapRow(slot)},${mapColumn(slot)} · Esc to finish")
}

internal fun EditorState.cancelMapTool() {
  tool = MapTool.SELECT
  notice = "Select · Drag a formation to move, or empty space to pan"
}

internal fun EditorState.mapKey(event: KeyEvent): Boolean {
  if (
    event.type != KeyEventType.KeyDown ||
      busy ||
      request != null ||
      error != null ||
      page != WorkspacePage.MAP ||
      event.isAltPressed ||
      event.isMetaPressed
  )
    return false
  val selected = groupOnMap()
  if (event.isCtrlPressed) {
    when (event.key) {
      Key.F -> openFind()
      Key.G -> showGrid = !showGrid
      Key.P -> placementLayer = !placementLayer
      Key.C -> if (region != null) copyArea() else return false
      Key.V -> if (clipboard != null) startPaste() else return false
      Key.D -> request = ActionRequest("clone", selected.singleOrNull()?.id ?: return false)
      Key.A -> selectGroup(visibleFormations().map { it.id }.toSet())
      else -> return false
    }
  } else
    when (event.key) {
      Key.Escape -> if (findOpen) findOpen = false else cancelMapTool()
      Key.F3 ->
        if (findOpen || mapSearch.isNotEmpty()) findNext(event.isShiftPressed) else openFind()
      Key.Delete ->
        if (selected.isNotEmpty())
          request =
            ActionRequest(if (selected.size > 1) "deleteGroup" else "delete", selected.first().id)
        else return false
      Key.S -> cancelMapTool()
      Key.G -> showGrid = !showGrid
      Key.M -> toggleMinimap(!minimapVisible)
      Key.R -> startMarquee()
      Key.B,
      Key.F,
      Key.I -> {
        if (tool == MapTool.SELECT) {
          tool = MapTool.TERRAIN
          paintValue = "0"
        }
        brushMode =
          when (event.key) {
            Key.I -> BrushMode.SAMPLE
            Key.F -> BrushMode.FILL
            else -> BrushMode.DRAW
          }
      }
      Key.Minus -> camera.zoom(.8f)
      Key.Equals,
      Key.Plus -> camera.zoom(1.25f)
      Key.Zero -> camera.fit.value = true
      else -> return false
    }
  return true
}
