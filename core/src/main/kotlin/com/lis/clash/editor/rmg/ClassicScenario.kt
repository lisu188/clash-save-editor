package com.lis.clash.editor.rmg

import com.lis.clash.editor.*
import com.lis.clash.toIndex

/** Use the same placement, player, visibility, unit, camera and trap operations as manual edits. */
internal fun ClassicMap.startCommands(): List<EditCommand> = buildList {
  fun set(id: RecordId, key: String, value: Number) {
    add(EditCommand.SetProperty(id, key, value.toString()))
  }
  val first = map.starts.indexOfFirst { it.player.human }
  map.starts.forEachIndexed { owner, castle ->
    val p = castle.player
    val at = castle.at
    add(EditCommand.ConfigurePlayer(owner, true, p.human, intelligence = 1, name = p.name))
    add(EditCommand.CreateBuilding(at.row, at.column, owner, p.castleType, p.name))
    val building = RecordId(RecordKind.BUILDING, owner)
    set(building, "storedMoney", p.treasury)
    set(building, "peasantCount", p.population)
    for (unit in castle.garrison) add(EditCommand.AddUnit(building, unit))
    val player = RecordId(RecordKind.PLAYER, owner)
    val army = map.armies.first { it.owner == owner }.at
    val left = (army.column - 4).coerceIn(0, map.size - 9)
    val top = (army.row - 3).coerceIn(0, map.size - 7)
    set(player, "cameraLeft", left)
    set(player, "cameraTop", top)
    if (owner == first) {
      val save = RecordId(RecordKind.SAVE)
      set(save, "mapViewLeft", left)
      set(save, "mapViewTop", top)
    }
  }
  for ((at, owner) in map.towers) add(
    EditCommand.CreateBuilding(at.row, at.column, owner, 0, "Watch"),
  )
  for ((slot, army) in map.armies.withIndex()) {
    add(EditCommand.CreateArmy(army.at.row, army.at.column, army.owner, army.units.first()))
    val id = RecordId(RecordKind.ARMY, slot)
    for (unit in army.units.drop(1)) add(EditCommand.AddUnit(id, unit))
  }
  for ((at, owner) in map.traps) add(EditCommand.SetTrap(toIndex(at.row, at.column), 1 shl owner))
  add(EditCommand.TurnPlayers(first, first))
}
