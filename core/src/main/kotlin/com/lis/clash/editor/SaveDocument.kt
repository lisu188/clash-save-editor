package com.lis.clash.editor

import com.lis.clash.SaveFormat as F
import com.lis.clash.editor.rmg.ClassicMap
import com.lis.clash.editor.rmg.RandomMapPlan
import com.lis.clash.editor.rmg.startCommands
import com.lis.clash.getClassDescriptor
import com.lis.clash.mapColumn
import com.lis.clash.mapRow
import com.lis.clash.objects.*
import com.lis.clash.toIndex
import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Authoritative bytes with copy-on-command transactions; decoded UI objects never own writable
 * state.
 */
class SaveDocument private constructor(dat: ByteArray, fac: ByteArray?, encoding: String) {
  private data class State(
    val dat: ByteArray,
    val fac: ByteArray?,
    val encoding: String,
    val action: String = "Open document",
    val origin: RandomMapPlan? = null,
  )

  private var state = State(dat.copyOf(), fac?.copyOf(), Charset.forName(encoding).name())
  val encoding: String
    get() = state.encoding

  /** Original settings for recreating a starting position. Edits live only in the working bytes. */
  val randomMapPlan: RandomMapPlan?
    get() = state.origin

  private var saved: State? = state
  private val undoStates = ArrayDeque<State>()
  private val redoStates = ArrayDeque<State>()
  var revision: Long = 0
    private set

  val dirty: Boolean
    get() = saved?.let { same(it, state) } != true

  val canUndo: Boolean
    get() = undoStates.isNotEmpty()

  val canRedo: Boolean
    get() = redoStates.isNotEmpty()

  fun history(): List<HistoryEntry> =
    (undoStates.toList() + state + redoStates.reversed()).mapIndexed { index, item ->
      HistoryEntry(
        index,
        item.action,
        index == undoStates.size,
        saved?.let { it === item || same(it, item) } == true,
      )
    }

  fun goToHistory(index: Int) {
    require(index in 0..(undoStates.size + redoStates.size)) {
      "History position is no longer available"
    }
    while (undoStates.size > index) undo()
    while (undoStates.size < index) redo()
  }

  /**
   * A detached document for comparison or asynchronous project recovery. Never shares mutable byte
   * arrays.
   */
  fun detachedCopy() = fromProject(state.dat, state.fac, state.encoding, state.origin)

  /** A recovery file is a checkpoint, never the document's user-selected project. */
  internal fun asRecoveredDraft() =
    detachedCopy().apply {
      state = state.copy(action = "Recover draft")
      saved = null
    }

  fun datBytes() = state.dat.copyOf()

  fun facBytes() = state.fac?.copyOf()

  fun markSaved() {
    saved = state
  }

  /**
   * Reinterpret legacy names without transcoding a byte. Subsequent text edits use this charset.
   */
  fun setEncoding(name: String) {
    commit(state.copy(encoding = Charset.forName(name).name(), action = "Choose encoding · $name"))
  }

  fun undo(): Boolean {
    if (undoStates.isEmpty()) return false
    redoStates.addLast(state)
    state = undoStates.removeLast()
    revision++
    return true
  }

  fun redo(): Boolean {
    if (redoStates.isEmpty()) return false
    undoStates.addLast(state)
    state = redoStates.removeLast()
    revision++
    return true
  }

  fun execute(command: EditCommand): RecordId? =
    executeAll(listOf(command), command.label()).single()

  /**
   * Every command operates on the same private copy. A failure leaves document and history intact.
   */
  fun executeAll(commands: List<EditCommand>, label: String): List<RecordId?> {
    require(commands.isNotEmpty() && label.isNotBlank())
    val working = Transaction(state.dat.copyOf(), state.fac?.copyOf())
    val result = commands.map(working::apply)
    commit(state.copy(dat = working.dat, fac = working.fac, action = label))
    return result
  }

  /**
   * Uses the same read-only placement checks as commit, including the complete building footprint.
   */
  fun placementProblem(moves: List<EditCommand.Move>): String? =
    try {
      Transaction(state.dat, state.fac).planMoves(moves)
      null
    } catch (problem: IllegalArgumentException) {
      problem.message ?: "Invalid placement"
    } catch (problem: IllegalStateException) {
      problem.message ?: "Cannot read placement dependencies"
    }

  /** Validate a palette stamp without allocating a new record or changing the undo stack. */
  fun creationProblem(command: EditCommand): String? =
    try {
      Transaction(state.dat, state.fac).planCreation(command)
      null
    } catch (problem: IllegalArgumentException) {
      problem.message ?: "Invalid placement"
    } catch (problem: IllegalStateException) {
      problem.message ?: "No available slot"
    } catch (_: java.nio.charset.CharacterCodingException) {
      "The name cannot be represented in the document encoding"
    }

  fun copyRegion(
    row: Int,
    column: Int,
    columns: Int,
    rows: Int,
    layers: MapFragment.Layers = MapFragment.Layers(),
    visible: Set<RecordId>? = null,
  ): MapFragment {
    val snap = snapshot()
    require(
      snap.mapWidth in 1..100 &&
        snap.mapHeight in 1..100 &&
        columns in 1..snap.mapWidth &&
        rows in 1..snap.mapHeight &&
        row in 0..(snap.mapHeight - rows) &&
        column in 0..(snap.mapWidth - columns),
    ) {
      "Selection is outside the active map"
    }
    val facts = FacDocument.parse(requireNotNull(state.fac) { "Copy requires the companion FAC" })
    facts.dependencyProblem(state.dat)?.let { throw IllegalArgumentException(it) }
    require(state.dat.int(F.ACTIVE_MISSION_FILE_OFFSET) == -1) {
      "Campaign regions cannot be copied"
    }
    val entities = buildList {
      for (entity in snap.entities) {
        if (visible != null && entity.id !in visible) continue
        val width = if (entity.id.kind == RecordKind.BUILDING && entity.type in 1..2) 2 else 1
        val dy = entity.row - row
        val dx = entity.column - column
        if (dy >= rows || dx >= columns || dy + width <= 0 || dx + width <= 0) continue
        require(dy >= 0 && dx >= 0 && dy + width <= rows && dx + width <= columns) {
          "Include the entire footprint of building #${entity.id.slot}"
        }
        require(entity.id.kind != RecordKind.BUILDING || entity.type in 0..2) {
          "Building type 3 is inspection-only"
        }
        require(entity.units.all { state.dat.u8(byteOffset(it.id) + 2) == entity.owner }) {
          "Formation has inconsistent unit ownership"
        }
        add(entity.copy(row = dy, column = dx))
      }
    }
    val cells = buildList {
      for (dy in 0 until rows) for (dx in 0 until columns) {
        val tile = snap.tiles[toIndex(row + dy, column + dx)]
        fun checked(value: Int, enabled: Boolean, supported: Set<Int>, layer: String): Int? {
          if (!enabled) return null
          require(value in supported) {
            "Unsupported $layer ID $value at ${tile.row},${tile.column}. Hide that layer to omit it."
          }
          return value
        }
        add(
          MapFragment.Cell(
            dy,
            dx,
            checked(tile.terrain, layers.terrain, TileEditingPolicy.terrainIds, "terrain"),
            checked(tile.overlay, layers.overlays, TileEditingPolicy.overlayIds, "overlay"),
            checked(tile.road, layers.roads, TileEditingPolicy.roadIds, "road"),
            tile.trapMask.takeIf { layers.traps },
          ),
        )
      }
    }
    require(
      entities.isNotEmpty() || layers.terrain || layers.overlays || layers.roads || layers.traps,
    ) {
      "There are no visible layers or formations to copy"
    }
    return MapFragment(columns, rows, cells, entities, state.dat.copyOf(), facts, encoding)
  }

  fun pasteProblem(part: MapFragment, row: Int, column: Int): String? =
    try {
      Transaction(state.dat.copyOf(), state.fac?.copyOf()).paste(part, row, column)
      null
    } catch (ex: IllegalArgumentException) {
      ex.message ?: "Invalid destination"
    } catch (ex: IllegalStateException) {
      ex.message ?: "Invalid destination"
    }

  fun pasteRegion(part: MapFragment, row: Int, column: Int): List<RecordId> {
    val draft = Transaction(state.dat.copyOf(), state.fac?.copyOf())
    val ids = draft.paste(part, row, column)
    commit(
      state.copy(
        dat = draft.dat,
        fac = draft.fac,
        action = "Paste ${part.columns} × ${part.rows} at $row,$column",
      ),
    )
    return ids
  }

  private fun commit(candidate: State) {
    if (!same(state, candidate)) {
      undoStates.addLast(state)
      if (undoStates.size > 50) undoStates.removeFirst()
      redoStates.clear()
      state = candidate
      revision++
    }
  }

  fun snapshot(): DocumentSnapshot {
    val b = state.dat
    val players =
      (0 until 5).map { slot ->
        val p = playerOffset(slot)
        PlayerSnapshot(
          RecordId(RecordKind.PLAYER, slot),
          b.text(p + 4, 11),
          b.int(p) != 0,
          b.int(p + 27) != 0,
          b.int(p + 31),
          b.int(p + 39),
        )
      }
    val entities = buildList {
      for (slot in 0 until 500) if (armyActive(b, slot)) {
        val id = RecordId(RecordKind.ARMY, slot)
        val p = byteOffset(id)
        add(
          EntitySnapshot(
            id,
            "Army $slot",
            b.signed16(p + 2),
            b.signed16(p),
            b.u8(p + 4),
            0,
            units(b, id),
          ),
        )
      }
      for (slot in 0 until 100) if (buildingActive(b, slot)) {
        val id = RecordId(RecordKind.BUILDING, slot)
        val p = byteOffset(id)
        add(
          EntitySnapshot(
            id,
            b.text(p + 5, 11),
            b.u8(p + 1),
            b.u8(p),
            b.u8(p + 2),
            b.u8(p + 4),
            units(b, id),
          ),
        )
      }
    }
    return DocumentSnapshot(
      b.text(0, 16),
      b.int(F.MAP_WIDTH_FILE_OFFSET),
      b.int(F.MAP_HEIGHT_FILE_OFFSET),
      List(10000) { slot ->
        val p = F.TILE_RECORDS_FILE_OFFSET + slot * 14
        TileSnapshot(
          slot,
          mapRow(slot),
          mapColumn(slot),
          b.u16(p),
          b.u16(p + 2),
          b.u16(p + 4),
          b.u16(F.OCCUPANCY_RECORDS_FILE_OFFSET + 2 * slot),
          b.u8(F.TRAP_MASK_RECORDS_FILE_OFFSET + slot),
        )
      },
      players,
      entities,
      revision,
      dirty,
      validate(),
    )
  }

  fun properties(id: RecordId): List<PropertySnapshot> {
    val obj = resolve(Save.parse(state.dat, Charset.forName(encoding)), id)
    return getClassDescriptor(obj::class)
      .getSimpleProperties()
      .sortedBy { it.index() }
      .map {
        val value = it.get(obj)
        PropertySnapshot(
          it.getName(),
          if (value is List<*>) value.joinToString(" ") else value.toString(),
          !it.isReadOnly() && !paired(id, it.getName()) && value !is List<*>,
        )
      }
  }

  // After the computer dismantles an empty watchtower, Clash retains its occupied anchor
  // and a loss event. Keep both reserved and out of the active building roster.
  private fun FacDocument.dependencyProblem(dat: ByteArray, expected: IntArray? = null): String? {
    val losses = mutableSetOf<Int>()
    return structuralProblem { owner, slot ->
      val p = buildingOffset(slot)
      val x = dat.u8(p)
      val y = dat.u8(p + 1)
      if (
        !losses.add(slot) ||
          dat.int(F.ACTIVE_MISSION_FILE_OFFSET) != -1 ||
          dat.int(playerOffset(owner)) == 0 ||
          dat.u8(p + 2) != owner ||
          dat.u8(p + 4) != 0 ||
          dat.signed16(p + 16) != -1 ||
          (0 until 12).any { dat.signed16(p + 18 + 31 * it) != -1 } ||
          x >= minOf(100, dat.int(F.MAP_WIDTH_FILE_OFFSET)) ||
          y >= minOf(100, dat.int(F.MAP_HEIGHT_FILE_OFFSET))
      )
        return@structuralProblem false
      val cell = toIndex(y, x)
      val marker = F.OCCUPANCY_BUILDING_INDEX_BASE + slot
      if (dat.u16(F.OCCUPANCY_RECORDS_FILE_OFFSET + 2 * cell) != marker)
        return@structuralProblem false
      expected?.set(cell, marker)
      true
    }
  }

  fun validate(forExport: Boolean = false): List<ValidationIssue> {
    val b = state.dat
    val issues = mutableListOf<ValidationIssue>()
    fun error(message: String, id: RecordId? = null) {
      issues += ValidationIssue(IssueSeverity.ERROR, message, id)
    }
    val columns = b.int(F.MAP_WIDTH_FILE_OFFSET)
    val rows = b.int(F.MAP_HEIGHT_FILE_OFFSET)
    if (rows !in 1..100 || columns !in 1..100)
      error("Map dimensions must each be within 1–100", RecordId(RecordKind.SAVE))
    val fac =
      state.fac?.let {
        runCatching { FacDocument.parse(it) }
          .getOrElse { ex ->
            error("Malformed FAC: ${ex.message}")
            null
          }
      }
    if (state.fac == null)
      issues +=
        ValidationIssue(
          if (forExport) IssueSeverity.ERROR else IssueSeverity.WARNING,
          "Companion FAC is missing; rules-dependent editing and playable export require it",
        )
    val expected = IntArray(F.TILE_RECORD_COUNT) { F.EMPTY_OCCUPANCY }
    fac?.dependencyProblem(b, expected)?.let {
      issues +=
        ValidationIssue(
          if (forExport && b.int(F.ACTIVE_MISSION_FILE_OFFSET) == -1) IssueSeverity.ERROR
          else IssueSeverity.WARNING,
          it,
        )
    }
    val assets = IntArray(5)
    for (kind in listOf(RecordKind.ARMY, RecordKind.BUILDING)) {
      for (slot in 0 until if (kind == RecordKind.ARMY) 500 else 100) {
        if (kind == RecordKind.BUILDING) {
          val p = buildingOffset(slot)
          val turns = b.signed16(p + 16)
          if (turns != -1 && b.u8(p + 4) !in 0..3) {
            error("Unsupported active building type ${b.u8(p+4)}", RecordId(kind, slot))
          }
          if (turns < -1) error("Invalid construction turns $turns", RecordId(kind, slot))
          if (!buildingActive(b, slot)) continue
        } else if (!armyActive(b, slot)) continue
        val id = RecordId(kind, slot)
        val p = byteOffset(id)
        val owner = b.u8(p + if (kind == RecordKind.ARMY) 4 else 2)
        val col = if (kind == RecordKind.ARMY) b.signed16(p) else b.u8(p)
        val row = if (kind == RecordKind.ARMY) b.signed16(p + 2) else b.u8(p + 1)
        if (owner !in 0..4 || b.int(playerOffset(owner.coerceIn(0, 4))) == 0)
          error("Entity owner must be an active player", id)
        else if (kind == RecordKind.ARMY || b.u8(p + 4) in 1..2 || b.signed16(p + 18) in 0..40)
          assets[owner]++
        val type = if (kind == RecordKind.ARMY) 0 else b.u8(p + 4)
        if (kind == RecordKind.BUILDING && type == 3) {
          issues +=
            ValidationIssue(
              IssueSeverity.WARNING,
              "Building type 3 footprint remains inspection-only",
              id,
            )
          continue
        }
        val width = if (kind == RecordKind.BUILDING && type in 1..2) 2 else 1
        if (kind == RecordKind.ARMY) {
          val count = b.int(p + 316)
          if (count !in 0..100) error("Invalid queued waypoint count $count", id)
          else
            for (index in 0 until count) {
              val pos = p + 320 + index * 4
              if (b.u8(pos) >= minOf(100, columns) || b.u8(pos + 1) >= minOf(100, rows)) {
                error("Movement waypoint $index is outside the active map", id)
                break
              }
            }
        }
        if (
          row < 0 || col < 0 || row + width > minOf(rows, 100) || col + width > minOf(columns, 100)
        )
          error("Entity footprint is outside the map", id)
        else if (!(kind == RecordKind.ARMY && b.u8(p + 720) != 0)) {
          for (r in row until row + width) for (c in col until col + width) {
            val tile = toIndex(r, c)
            if (expected[tile] != 65535) error("Entity footprints overlap at $r,$c", id)
            expected[tile] = occupant(id)
          }
        }
        val (unitBase, count) = unitRange(id)
        var empty = false
        for (u in 0 until count) {
          val up = unitBase + u * 31
          val ut = b.signed16(up)
          if (ut == -1) empty = true
          else {
            val unit =
              RecordId(
                if (kind == RecordKind.ARMY) RecordKind.ARMY_UNIT else RecordKind.BUILDING_UNIT,
                slot,
                u,
              )
            if (ut !in 0..40) error("Unsupported unit type $ut in slot $u", unit)
            if (empty) error("Unit slots must form a packed sequence", unit)
            if (b.u8(up + 2) != owner) error("Unit owner differs from its containing entity", unit)
            if (ut !in 31..32 && b.u8(up + 9) !in 1..100)
              error("Unit health must be within 1–100", unit)
            if (b.u8(up + 10) > 100 || b.u8(up + 11) > 20)
              error("Unit fatigue must be 0–100 and morale 0–20", unit)
          }
        }
      }
    }
    for (slot in expected.indices) {
      val actual = b.u16(F.OCCUPANCY_RECORDS_FILE_OFFSET + 2 * slot)
      if (actual != expected[slot])
        error(
          "Occupancy at ${mapRow(slot)},${mapColumn(slot)} is $actual, expected ${expected[slot]} from footprints",
          RecordId(RecordKind.TILE, slot),
        )
    }
    if (forExport) {
      if (
        columns in 1..100 &&
          rows in 1..100 &&
          (columns != 100 || rows != 100) &&
          b.int(F.ACTIVE_MISSION_FILE_OFFSET) == -1
      ) {
        issues += ValidationIssue.CUSTOM_MAP_SIZE
      }
      val visibleTiles =
        (0 until rows.coerceIn(0, 100)).flatMap { r ->
          (0 until columns.coerceIn(0, 100)).map { c -> toIndex(r, c) }
        }
      for (slot in visibleTiles) {
        val p = F.TILE_RECORDS_FILE_OFFSET + slot * 14
        val ground = b.u16(p)
        val overlay = b.u16(p + 2)
        val road = b.u16(p + 4)
        val trap = b.u8(F.TRAP_MASK_RECORDS_FILE_OFFSET + slot)
        val occupied = expected[slot] != 65535
        val id = RecordId(RecordKind.TILE, slot)
        if (
          ground !in 0..1023 ||
            (overlay != 65535 && overlay !in 0..1023) ||
            (road != 65535 && road !in 0..1023)
        ) {
          error(
            "Visible terrain cannot contain empty cells or sprite IDs outside the supported 1024-entry table · ${mapRow(slot)},${mapColumn(slot)}",
            id,
          )
        }
        if (trap != 0 && (ground != 0 && ground != 4 || overlay != 65535 || occupied))
          issues +=
            ValidationIssue(
              IssueSeverity.WARNING,
              "Trap on occupied or nonstandard ground · Check tile ${mapRow(slot)},${mapColumn(slot)}",
              id,
            )
        if (occupied && (ground == 752 || ground == 755 || overlay in 728..739))
          issues +=
            ValidationIssue(
              IssueSeverity.WARNING,
              "Treasure or religious site overlaps a formation at ${mapRow(slot)},${mapColumn(slot)}",
              id,
            )
      }
      val active = (0..4).filter { b.int(playerOffset(it)) != 0 }
      val activeMask = active.fold(0) { mask, slot -> mask or (1 shl slot) }
      for (slot in 0 until 10000) {
        val trapMask = b.u8(F.TRAP_MASK_RECORDS_FILE_OFFSET + slot)
        if (trapMask and activeMask.inv() != 0)
          error(
            "Trap owner mask must reference active players only",
            RecordId(RecordKind.TILE, slot),
          )
        if (trapMask != 0 && (mapRow(slot) >= rows || mapColumn(slot) >= columns))
          error("Trap is outside the active map", RecordId(RecordKind.TILE, slot))
      }
      if (active.size < 2) error("Playable export requires at least two active players")
      if (active.none { b.int(playerOffset(it) + 27) != 0 })
        error("Playable export requires at least one human player")
      active
        .filter { assets[it] == 0 }
        .forEach {
          error("Player $it needs an army or qualifying building", RecordId(RecordKind.PLAYER, it))
        }
      if (
        b.int(F.TURN_OWNER_FILE_OFFSET) !in active || b.int(F.VIEWED_PLAYER_FILE_OFFSET) !in active
      )
        error("Turn owner and viewed player must be active")
      if (fac != null && b.int(F.ACTIVE_MISSION_FILE_OFFSET) == -1) {
        val playerFacts =
          fac.forms
            .map { it.atoms }
            .filter { it.size == 9 && it[0] == "gameinfo" }
            .groupBy { it[2].toIntOrNull() }
        active.forEach { slot ->
          val p = playerOffset(slot)
          val expectedFact =
            listOf(
              "gameinfo",
              "gracz",
              "$slot",
              "komputer",
              "${1 - b.int(p + 27)}",
              "inteligencja",
              "${b.int(p + 31)}",
              "chrzesc",
              "${b.int(p + 39)}",
            )
          val facts = playerFacts[slot].orEmpty()
          val player = RecordId(RecordKind.PLAYER, slot)
          if (facts.size != 1)
            error("Player $slot requires one FAC gameinfo entry, found ${facts.size}", player)
          else if (facts.single() != expectedFact)
            error("FAC gameinfo does not match player $slot", player)
        }
        if (playerFacts.keys.any { it !in active })
          error("FAC gameinfo references an inactive player")
        if (fac.forms.count { it.atoms == listOf("misja", "-1") } != 1)
          error("FAC requires one free-game mission fact")
        if (fac.forms.count { it.atoms == listOf("initial-fact") } != 1)
          error("FAC requires one initial-fact")
        for (form in fac.forms) {
          val a = form.atoms
          val building =
            when {
              a.size == 4 && a.take(3) == listOf("zamek", "w", "budowie") -> a[3].toIntOrNull()
              a.size == 3 && a.take(2) == listOf("zbudowano", "zamek") -> a[2].toIntOrNull()
              a.size == 4 && a[0] == "schemat" -> a[2].toIntOrNull()
              else -> null
            }
          if (building != null && building in 0..99) {
            val target = RecordId(RecordKind.BUILDING, building)
            if (!buildingActive(b, building))
              error("FAC ${a[0]} references an inactive building $building", target)
            else if (a[0] == "schemat" && a[1].toIntOrNull() != b.u8(buildingOffset(building) + 2))
              error("FAC scheme owner differs from building $building", target)
            else if (a[0] == "zamek" && b.signed16(buildingOffset(building) + 16) == 0)
              error("FAC construction fact references completed building $building", target)
            else if (a[0] == "zbudowano" && b.signed16(buildingOffset(building) + 16) != 0)
              error("FAC completed fact references unfinished building $building", target)
          }
        }
        val siteFacts =
          fac.forms
            .map { it.atoms }
            .filter { it.firstOrNull() in setOf("swiatynia", "skarb", "zamek_place", "pulapka") }
            .groupingBy { it }
            .eachCount()
        if (
          siteFacts.keys.any {
            it.size != 3 ||
              it[1].toIntOrNull() !in 0 until columns ||
              it[2].toIntOrNull() !in 0 until rows
          }
        )
          error("FAC site facts reference cells outside the active map")
        for (slot in visibleTiles) {
          val p = F.TILE_RECORDS_FILE_OFFSET + slot * 14
          for ((kind, present) in
            listOf(
              "swiatynia" to (b.u16(p + 2) in 728..739),
              "skarb" to (b.u16(p) in setOf(752, 755)),
              "zamek_place" to (b.u16(p) in setOf(707, 711)),
              "pulapka" to (b.u8(F.TRAP_MASK_RECORDS_FILE_OFFSET + slot) != 0),
            )) {
            val count = siteFacts[listOf(kind, "${mapColumn(slot)}", "${mapRow(slot)}")] ?: 0
            if ((present && count != 1) || (!present && count != 0))
              error(
                "FAC $kind facts do not match tile ${mapRow(slot)},${mapColumn(slot)}",
                RecordId(RecordKind.TILE, slot),
              )
          }
        }
      }
    }
    return issues.distinct()
  }

  private inner class Transaction(val dat: ByteArray, var fac: ByteArray?) {
    private fun rules(): FacDocument {
      require(dat.int(F.ACTIVE_MISSION_FILE_OFFSET) == -1) {
        "Structural editing is unavailable for campaign saves because objectives can reference fixed entities and coordinates"
      }
      val parsed =
        FacDocument.parse(requireNotNull(fac) { "This operation requires the companion FAC" })
      parsed.dependencyProblem(dat)?.let { throw IllegalArgumentException(it) }
      return parsed
    }

    private fun updateRules(transform: (FacDocument) -> FacDocument) {
      fac = transform(rules()).toByteArray()
    }

    private fun requireEntity(id: RecordId) {
      byteOffset(id)
      require(
        when (id.kind) {
          RecordKind.ARMY -> armyActive(dat, id.slot)
          RecordKind.BUILDING -> buildingActive(dat, id.slot)
          else -> false
        },
      ) {
        "Select an active army or building"
      }
      if (id.kind == RecordKind.BUILDING)
        require(dat.u8(byteOffset(id) + 4) in 0..2) { "Building type 3 is inspection-only" }
      val (base, count) = unitRange(id)
      var emptySeen = false
      repeat(count) { slot ->
        val type = dat.signed16(base + 31 * slot)
        if (type == -1) emptySeen = true
        else {
          require(type in 0..40 && !emptySeen) {
            "Malformed unit sequence; preserve this record for advanced inspection"
          }
        }
      }
    }

    private fun owner(value: Int) {
      require(value in 0..4 && dat.int(playerOffset(value)) != 0) {
        "Owner must be an active player 0–4"
      }
    }

    private fun position(row: Int, col: Int, width: Int, moving: Set<Int> = emptySet()): List<Int> {
      val columns = dat.int(F.MAP_WIDTH_FILE_OFFSET)
      val rows = dat.int(F.MAP_HEIGHT_FILE_OFFSET)
      require(rows in 1..100 && columns in 1..100) {
        "Map bounds must be within 1–100 before placing entities"
      }
      require(
        row in 0 until rows &&
          col in 0 until columns &&
          row <= rows - width &&
          col <= columns - width,
      ) {
        "Footprint is outside the map"
      }
      return (row until row + width)
        .flatMap { r -> (col until col + width).map { c -> toIndex(r, c) } }
        .also { cells ->
          require(
            cells.all {
              val v = dat.u16(F.OCCUPANCY_RECORDS_FILE_OFFSET + 2 * it)
              v == 65535 || v in moving
            },
          ) {
            "Target footprint is occupied"
          }
          require(
            cells.all { slot ->
              val p = F.TILE_RECORDS_FILE_OFFSET + slot * 14
              dat.u16(p) in TileEditingPolicy.placementGroundIds &&
                dat.u16(p + 2) == 65535 &&
                dat.u8(F.TRAP_MASK_RECORDS_FILE_OFFSET + slot) == 0
            },
          ) {
            "Placement requires supported clear ground (0, 4, 707 or 711), without sites or traps"
          }
        }
    }

    private fun clearOccupancy(id: RecordId) {
      for (slot in 0 until 10000) if (
        dat.u16(F.OCCUPANCY_RECORDS_FILE_OFFSET + slot * 2) == occupant(id)
      )
        dat.put(F.OCCUPANCY_RECORDS_FILE_OFFSET + slot * 2, 2, 65535)
    }

    fun planCreation(command: EditCommand): RecordId {
      rules()
      return when (command) {
        is EditCommand.CreateArmy -> {
          owner(command.owner)
          position(command.row, command.column, 1)
          require(command.unitType in actionPoints.indices) { "Unit creation supports types 0–34" }
          free(RecordKind.ARMY)
        }
        is EditCommand.CreateBuilding -> {
          owner(command.owner)
          require(command.type in 0..2) { "Only building types 0–2 are supported" }
          position(command.row, command.column, if (command.type == 0) 1 else 2)
          ByteArray(11).writeText(0, 11, command.name)
          free(RecordKind.BUILDING)
        }
        else -> throw IllegalArgumentException("Expected an army or building")
      }
    }

    fun planMoves(moves: List<EditCommand.Move>): List<Pair<EditCommand.Move, List<Int>>> {
      rules()
      require(moves.isNotEmpty()) { "Select at least one formation" }
      val moving =
        moves
          .map { move ->
            requireEntity(move.id)
            occupant(move.id)
          }
          .toSet()
      require(moving.size == moves.size) { "A formation cannot move twice in one drag" }
      val claimed = mutableSetOf<Int>()
      return moves.map { move ->
        val width =
          if (move.id.kind == RecordKind.BUILDING && dat.u8(byteOffset(move.id) + 4) in 1..2) 2
          else 1
        val cells = position(move.row, move.column, width, moving)
        require(cells.all { claimed.add(it) }) { "Selected footprints overlap" }
        move to cells
      }
    }

    private fun applyMoves(moves: List<EditCommand.Move>): RecordId {
      val changed =
        planMoves(moves).filter { (move, _) ->
          val p = byteOffset(move.id)
          if (move.id.kind == RecordKind.ARMY)
            dat.signed16(p) != move.column || dat.signed16(p + 2) != move.row
          else dat.u8(p) != move.column || dat.u8(p + 1) != move.row
        }
      changed.forEach { (move, _) -> clearOccupancy(move.id) }
      changed.forEach { (move, cells) -> place(move.id, move.row, move.column, cells) }
      return moves.first().id
    }

    private fun move(id: RecordId, row: Int, column: Int) {
      requireEntity(id)
      val width = if (id.kind == RecordKind.BUILDING && dat.u8(byteOffset(id) + 4) in 1..2) 2 else 1
      val cells = position(row, column, width)
      clearOccupancy(id)
      place(id, row, column, cells)
    }

    private fun place(id: RecordId, row: Int, column: Int, cells: List<Int>) {
      val p = byteOffset(id)
      val army = id.kind == RecordKind.ARMY
      dat.put(p, if (army) 2 else 1, column)
      dat.put(p + if (army) 2 else 1, if (army) 2 else 1, row)
      if (army) {
        dat.fill(0, p + 316, p + 720)
        dat[p + 720] = 0
      }
      cells.forEach { dat.put(F.OCCUPANCY_RECORDS_FILE_OFFSET + 2 * it, 2, occupant(id)) }
      reveal(dat, row, column, dat.u8(p + if (army) 4 else 2))
    }

    private fun free(kind: RecordKind): RecordId {
      val slot =
        (0 until if (kind == RecordKind.ARMY) 500 else 100).firstOrNull {
          if (kind == RecordKind.ARMY)
            (0 until 10).all { u -> dat.signed16(armyOffset(it) + 6 + u * 31) == -1 }
          else
            dat.u8(buildingOffset(it) + 4) == 255 &&
              dat.signed16(buildingOffset(it) + 16) == -1 &&
              (0 until 12).all { u -> dat.signed16(buildingOffset(it) + 18 + u * 31) == -1 }
        } ?: error("${kind.name.lowercase()} table is full")
      return RecordId(kind, slot)
    }

    fun paste(part: MapFragment, row: Int, column: Int): List<RecordId> {
      rules()
      require(part.encoding == encoding) { "Copy the region again after changing text encoding" }
      val columns = dat.int(F.MAP_WIDTH_FILE_OFFSET)
      val rows = dat.int(F.MAP_HEIGHT_FILE_OFFSET)
      require(
        rows in 1..100 &&
          columns in 1..100 &&
          row in 0..(rows - part.rows) &&
          column in 0..(columns - part.columns),
      ) {
        "Paste would cross the map edge"
      }
      fun index(cell: MapFragment.Cell) = toIndex(row + cell.row, column + cell.column)
      val paints = mutableMapOf<Triple<Int?, Int?, Int?>, MutableList<Int>>()
      val traps = mutableMapOf<Int, MutableList<Int>>()
      val clear = mutableListOf<Int>()
      for (cell in part.cells) {
        val slot = index(cell)
        val p = F.TILE_RECORDS_FILE_OFFSET + slot * 14
        require(dat.u16(F.OCCUPANCY_RECORDS_FILE_OFFSET + 2 * slot) == 65535) {
          "Paste area is occupied at ${mapRow(slot)},${mapColumn(slot)}"
        }
        val current = dat.u8(F.TRAP_MASK_RECORDS_FILE_OFFSET + slot)
        if (current != 0 && cell.trap == 0) clear += slot
        if (cell.trap != null && cell.trap != 0 && cell.trap != current)
          traps.getOrPut(cell.trap) { mutableListOf() }.add(slot)
        if (cell.terrain != null || cell.overlay != null || cell.road != null) {
          val ground = cell.terrain ?: dat.u16(p)
          val cover = cell.overlay ?: dat.u16(p + 2)
          if ((cell.trap ?: current) != 0)
            require(ground in setOf(0, 4) && cover == 65535) {
              "A trap needs clear ordinary ground"
            }
          paints
            .getOrPut(Triple(cell.terrain, cell.overlay, cell.road)) { mutableListOf() }
            .add(slot)
        }
      }
      if (clear.isNotEmpty()) apply(EditCommand.SetTraps(clear, 0))
      for ((layers, cells) in paints) apply(
        EditCommand.PaintTiles(cells, layers.first, layers.second, layers.third),
      )
      for ((mask, cells) in traps) apply(EditCommand.SetTraps(cells, mask))
      return part.entities.map { entity ->
        owner(entity.owner)
        val id = free(entity.id.kind)
        val from = byteOffset(entity.id)
        val to = byteOffset(id)
        part.original.copyInto(dat, to, from, from + recordSize(id))
        dat.put(to + if (id.kind == RecordKind.ARMY) 721 else 463, 4, 0)
        if (id.kind == RecordKind.BUILDING) {
          updateRules { it.cloneBuilding(entity.id.slot, id.slot, part.rules) }
          if (entity.type == 2 && dat.int(playerOffset(entity.owner) + 43) == -1)
            dat.put(playerOffset(entity.owner) + 43, 4, id.slot)
        }
        move(id, row + entity.row, column + entity.column)
        id
      }
    }

    private fun resize(command: EditCommand.ResizeMap) {
      val rules = rules()
      val columns = command.columns
      val rows = command.rows
      val oldColumns = dat.int(F.MAP_WIDTH_FILE_OFFSET)
      val oldRows = dat.int(F.MAP_HEIGHT_FILE_OFFSET)
      require(columns in 1..100 && rows in 1..100 && oldRows in 1..100 && oldColumns in 1..100) {
        "Map dimensions must each be within 1–100"
      }
      if (columns == oldColumns && rows == oldRows) return
      fun inside(row: Int, col: Int, extent: Int = 1) =
        row >= 0 && col >= 0 && row <= rows - extent && col <= columns - extent
      for (slot in 0 until F.ARMY_RECORD_COUNT) if (armyActive(dat, slot)) {
        val p = armyOffset(slot)
        require(inside(dat.signed16(p + 2), dat.signed16(p))) {
          "Army #$slot would be outside the map"
        }
        val count = dat.int(p + 316)
        require(count in 0..100) { "Army #$slot has an invalid path length" }
        for (i in 0 until count) {
          val offset = p + 320 + 4 * i
          require(inside(dat.u8(offset + 1), dat.u8(offset))) {
            "Army #$slot has a waypoint outside the new map"
          }
        }
      }
      for (slot in 0 until F.BUILDING_RECORD_COUNT) if (buildingActive(dat, slot)) {
        val p = buildingOffset(slot)
        val type = dat.u8(p + 4)
        require(type in 0..2) { "Building type 3 is inspection-only" }
        require(inside(dat.u8(p + 1), dat.u8(p), if (type == 0) 1 else 2)) {
          "Building #$slot would be cut by the new map boundary"
        }
      }
      for (slot in 0 until F.TILE_RECORD_COUNT) {
        val row = mapRow(slot)
        val col = mapColumn(slot)
        val p = F.TILE_RECORDS_FILE_OFFSET + slot * F.TILE_RECORD_SIZE
        if (inside(row, col)) {
          if (row >= oldRows || col >= oldColumns)
            require(
              dat.u16(p) in 0..1023 &&
                listOf(2, 4).all { dat.u16(p + it) == 65535 || dat.u16(p + it) in 0..1023 },
            ) {
              "Cannot expose an uninitialized tile at $row,$col"
            }
        } else {
          require(dat.u16(F.OCCUPANCY_RECORDS_FILE_OFFSET + 2 * slot) == 65535) {
            "Occupancy at $row,$col would be outside the map"
          }
          require(dat.u8(F.TRAP_MASK_RECORDS_FILE_OFFSET + slot) == 0) {
            "A trap at $row,$col would be outside the map"
          }
          if (row < oldRows && col < oldColumns)
            require(dat.u16(p) !in listOf(707, 711, 752, 755) && dat.u16(p + 2) !in 728..739) {
              "A site at $row,$col would be outside the map"
            }
        }
      }
      for (form in rules.forms) {
        val a = form.atoms
        if (a.firstOrNull() in setOf("zamek_place", "swiatynia", "skarb", "pulapka"))
          require(inside(a[2].toInt(), a[1].toInt())) { "FAC ${a[0]} lies outside the new map" }
      }
      val portCol = dat.int(F.PORT_ROW_FILE_OFFSET)
      val portRow = dat.int(F.PORT_COLUMN_FILE_OFFSET)
      require((portRow == -1 && portCol == -1) || inside(portRow, portCol)) {
        "The port would be outside the map"
      }
      for (slot in 0..4) {
        val base = playerOffset(slot)
        if (dat.int(base) == 0) continue
        for (i in 0..9) {
          val transfer = base + 1357 + 6 * i
          if (dat.u8(transfer) != 255)
            require(inside(dat.u16(transfer + 4), dat.u16(transfer + 2))) {
              "Player #$slot has a prisoner transfer outside the new map"
            }
        }
      }
      // The physical stride, inactive tile records, fog, and all unrelated bytes stay untouched.
      dat.put(F.MAP_WIDTH_FILE_OFFSET, 4, columns)
      dat.put(F.MAP_HEIGHT_FILE_OFFSET, 4, rows)
      fun resetOffMapCamera(p: Int) {
        if (!inside(dat.int(p + 4), dat.int(p))) {
          dat.put(p, 4, 0)
          dat.put(p + 4, 4, 0)
        }
      }
      resetOffMapCamera(F.MAP_VIEW_LEFT_FILE_OFFSET)
      for (slot in 0..4) if (dat.int(playerOffset(slot)) != 0)
        resetOffMapCamera(playerOffset(slot) + 15)
    }

    fun apply(command: EditCommand): RecordId? =
      when (command) {
        is EditCommand.ResizeMap -> {
          resize(command)
          null
        }
        is EditCommand.TurnPlayers -> {
          rules()
          owner(command.turnOwner)
          owner(command.viewedPlayer)
          dat.put(F.TURN_OWNER_FILE_OFFSET, 4, command.turnOwner)
          dat.put(F.VIEWED_PLAYER_FILE_OFFSET, 4, command.viewedPlayer)
          null
        }
        is EditCommand.BuildingScheme -> {
          val id = command.id
          require(id.kind == RecordKind.BUILDING) { "A scheme belongs to a building" }
          requireEntity(id)
          val player = dat.u8(byteOffset(id) + 2)
          owner(player)
          updateRules { it.scheme(id.slot, player, command.scheme) }
          id
        }
        is EditCommand.SetProperty -> {
          require(!paired(command.id, command.property)) {
            "${command.property} requires a transactional editing command"
          }
          val save = Save.parse(dat, Charset.forName(encoding))
          val obj = resolve(save, command.id)
          val descriptor =
            requireNotNull(getClassDescriptor(obj::class).getSimpleProperty(command.property)) {
              "Unknown property ${command.property}"
            }
          require(!descriptor.isReadOnly()) { "${command.property} is read-only runtime state" }
          if (obj is com.lis.clash.objects.Unit) {
            val range =
              when (command.property) {
                "currentHealthPercent" -> if (obj.typeId in 31..32) 0..255 else 1..100
                "fatigue" -> 0..100
                "morale" -> 0..20
                else -> null
              }
            if (range != null)
              require(command.value.toIntOrNull() in range) {
                "${command.property} must be within ${range.first}–${range.last}"
              }
          }
          try {
            descriptor.setString(obj, command.value)
          } catch (failure: java.lang.reflect.InvocationTargetException) {
            throw failure.targetException
          }
          save.toByteArray().copyInto(dat)
          command.id
        }
        is EditCommand.ConfigurePlayer -> {
          rules()
          require(command.slot in 0..4)
          require(command.intelligence in 0..2)
          require(command.religion in 0..1)
          if (!command.active)
            require(
              (0 until 500).none {
                armyActive(dat, it) && dat.u8(armyOffset(it) + 4) == command.slot
              } &&
                (0 until 100).none {
                  buildingActive(dat, it) && dat.u8(buildingOffset(it) + 2) == command.slot
                } &&
                (0 until 10000).none {
                  dat.u8(F.TRAP_MASK_RECORDS_FILE_OFFSET + it) and (1 shl command.slot) != 0
                },
            ) {
              "Transfer or delete the player's entities and traps before deactivation"
            }
          val p = playerOffset(command.slot)
          dat.put(p, 4, if (command.active) 1 else 0)
          dat.writeText(p + 4, 11, command.name)
          dat.put(p + 27, 4, if (command.human) 1 else 0)
          dat.put(p + 31, 4, command.intelligence)
          dat.put(p + 39, 4, command.religion)
          updateRules {
            it.player(
              command.slot,
              command.active,
              command.human,
              command.intelligence,
              command.religion,
            )
          }
          val first = (0..4).firstOrNull { dat.int(playerOffset(it)) != 0 } ?: 0
          for (offset in listOf(F.TURN_OWNER_FILE_OFFSET, F.VIEWED_PLAYER_FILE_OFFSET)) {
            val old = dat.int(offset)
            if (old !in 0..4 || dat.int(playerOffset(old.coerceIn(0, 4))) == 0)
              dat.put(offset, 4, first)
          }
          RecordId(RecordKind.PLAYER, command.slot)
        }
        is EditCommand.CreateArmy -> {
          val id = planCreation(command)
          val p = byteOffset(id)
          dat.fill(0, p, p + 725)
          repeat(10) { dat.put(p + 6 + it * 31, 2, -1) }
          initUnit(dat, p + 6, command.unitType, command.owner)
          dat[p + 4] = command.owner.toByte()
          move(id, command.row, command.column)
          id
        }
        is EditCommand.CreateBuilding -> {
          val id = planCreation(command)
          val p = byteOffset(id)
          dat.fill(0, p, p + 467)
          dat[p + 2] = command.owner.toByte()
          dat[p + 3] = command.owner.toByte()
          dat[p + 4] = command.type.toByte()
          dat.writeText(p + 5, 11, command.name)
          // Building_New initializes work remaining to 100/300. Editor placement is a completed
          // scenario building.
          dat.put(p + 16, 2, 0)
          repeat(12) {
            dat.put(p + 18 + it * 31, 2, -1)
            dat[p + 402 + it] = (-1).toByte()
          }
          dat[p + 402] = 0
          dat[p + 414] = (-1).toByte()
          dat[p + 434] = 50
          dat[p + 437] = 50
          // The completed-construction branch of Unit_UpdatePerTurn initializes every integrity
          // byte to 100.
          dat.fill(100, p + 422, p + 429)
          val human = dat.int(playerOffset(command.owner) + 27) != 0
          if (command.type != 0) {
            dat.put(p + 438, 4, if (human) 200 else 300)
            dat.put(p + 430, 2, if (human) 100 else 250)
          }
          if (command.type == 1) {
            dat[p + 421] = 1
            dat[p + 416] = 2
            dat.put(p + 430, 2, 0)
          }
          dat[p + 444] = (dat.u8(playerOffset(command.owner) + 47) and 7).toByte()
          repeat(3) { dat[p + 445 + it * 6] = (-1).toByte() }
          if (command.type == 2 && dat.int(playerOffset(command.owner) + 43) == -1)
            dat.put(playerOffset(command.owner) + 43, 4, id.slot)
          move(id, command.row, command.column)
          id
        }
        is EditCommand.Move -> applyMoves(listOf(command))
        is EditCommand.MoveMany -> applyMoves(command.moves)
        is EditCommand.AdjustUnits -> {
          requireEntity(command.id)
          command.health?.let { require(it in 1..100) { "Health must be within 1–100" } }
          command.fatigue?.let { require(it in 0..100) { "Fatigue must be within 0–100" } }
          command.morale?.let { require(it in 0..20) { "Morale must be within 0–20" } }
          val (base, count) = unitRange(command.id)
          repeat(count) { slot ->
            val p = base + 31 * slot
            val type = dat.signed16(p)
            // Cargo uses the health byte as a quantity. Unknown types stay untouched.
            if (type in 0..34 && type !in 31..32) {
              command.health?.let { dat[p + 9] = it.toByte() }
              command.fatigue?.let { dat[p + 10] = it.toByte() }
              command.morale?.let { dat[p + 11] = it.toByte() }
            }
          }
          command.id
        }
        is EditCommand.Clone -> {
          rules()
          requireEntity(command.id)
          val id = free(command.id.kind)
          val p = byteOffset(id)
          val from = byteOffset(command.id)
          dat.copyInto(dat, p, from, from + recordSize(id))
          dat.put(p + if (id.kind == RecordKind.ARMY) 721 else 463, 4, 0)
          if (id.kind == RecordKind.BUILDING) {
            updateRules { it.cloneBuilding(command.id.slot, id.slot) }
            val owner = dat.u8(p + 2)
            if (dat.u8(p + 4) == 2 && dat.int(playerOffset(owner) + 43) == -1)
              dat.put(playerOffset(owner) + 43, 4, id.slot)
          }
          move(id, command.row, command.column)
          id
        }
        is EditCommand.Delete -> {
          rules()
          requireEntity(command.id)
          val p = byteOffset(command.id)
          clearOccupancy(command.id)
          val (base, count) = unitRange(command.id)
          repeat(count) { dat.put(base + 31 * it, 2, -1) }
          if (command.id.kind == RecordKind.ARMY) {
            dat.fill(0, p + 316, p + 725)
          } else {
            dat[p + 4] = (-1).toByte()
            dat.put(p + 16, 2, -1)
            dat.put(p + 463, 4, 0)
            updateRules { it.removeBuilding(command.id.slot) }
            for (player in 0..4) if (dat.int(playerOffset(player) + 43) == command.id.slot)
              dat.put(playerOffset(player) + 43, 4, -1)
          }
          null
        }
        is EditCommand.ChangeOwner -> {
          rules()
          requireEntity(command.id)
          owner(command.owner)
          val p = byteOffset(command.id)
          val oldOwner = dat.u8(p + if (command.id.kind == RecordKind.ARMY) 4 else 2)
          if (oldOwner != command.owner) {
            dat[p + if (command.id.kind == RecordKind.ARMY) 4 else 2] = command.owner.toByte()
            val (base, count) = unitRange(command.id)
            repeat(count) {
              if (dat.signed16(base + 31 * it) != -1)
                dat[base + 31 * it + 2] = command.owner.toByte()
            }
            if (command.id.kind == RecordKind.ARMY) dat.fill(0, p + 316, p + 720)
            else {
              dat[p + 3] = command.owner.toByte()
              updateRules { it.buildingOwner(command.id.slot, command.owner) }
              if (oldOwner in 0..4 && dat.int(playerOffset(oldOwner) + 43) == command.id.slot) {
                val next =
                  (0 until 100).firstOrNull {
                    buildingActive(dat, it) &&
                      dat.u8(buildingOffset(it) + 2) == oldOwner &&
                      dat.u8(buildingOffset(it) + 4) == 2
                  } ?: -1
                dat.put(playerOffset(oldOwner) + 43, 4, next)
              }
              if (dat.u8(p + 4) == 2 && dat.int(playerOffset(command.owner) + 43) == -1)
                dat.put(playerOffset(command.owner) + 43, 4, command.id.slot)
            }
          }
          command.id
        }
        is EditCommand.AddUnit -> {
          rules()
          requireEntity(command.id)
          val (base, count) = unitRange(command.id)
          val slot =
            (0 until count).firstOrNull { dat.signed16(base + it * 31) == -1 }
              ?: error("Unit capacity is $count")
          val p = byteOffset(command.id)
          initUnit(
            dat,
            base + slot * 31,
            command.type,
            dat.u8(p + if (command.id.kind == RecordKind.ARMY) 4 else 2),
          )
          if (command.id.kind == RecordKind.ARMY) dat.fill(0, p + 316, p + 720)
          else dat[p + 390 + slot] = 0
          command.id
        }
        is EditCommand.RemoveUnit -> {
          rules()
          requireEntity(command.id)
          val (base, count) = unitRange(command.id)
          val occupied = (0 until count).takeWhile { dat.signed16(base + it * 31) != -1 }
          require(command.unitSlot in occupied) { "Unit slot is empty" }
          if (command.id.kind == RecordKind.ARMY && occupied.size == 1)
            apply(EditCommand.Delete(command.id))
          else {
            dat.copyInto(
              dat,
              base + command.unitSlot * 31,
              base + (command.unitSlot + 1) * 31,
              base + occupied.size * 31,
            )
            dat.put(base + (occupied.size - 1) * 31, 2, -1)
            if (command.id.kind == RecordKind.BUILDING) {
              val orders = byteOffset(command.id) + 390
              dat.copyInto(
                dat,
                orders + command.unitSlot,
                orders + command.unitSlot + 1,
                orders + occupied.size,
              )
              dat[orders + occupied.size - 1] = 0
            } else dat.fill(0, byteOffset(command.id) + 316, byteOffset(command.id) + 720)
            command.id
          }
        }
        is EditCommand.PaintTiles -> {
          val originalRules = rules()
          val sites = mutableListOf<FacDocument.SiteEdit>()
          command.terrain?.let {
            require(it in TileEditingPolicy.terrainIds) {
              "Terrain editing supports IDs ${TileEditingPolicy.terrainIds}; port creation is unavailable"
            }
          }
          command.overlay?.let {
            require(it in TileEditingPolicy.overlayIds) {
              "Overlay editing supports religious sites 728–739 or 65535 to clear"
            }
          }
          command.road?.let {
            require(it in TileEditingPolicy.roadIds) {
              "Road editing supports 866–876, 949–952 or 65535 to clear"
            }
          }
          val slots = command.slots.distinct()
          require(slots.all { it in 0 until 10000 })
          require(
            slots.all {
              mapColumn(it) < dat.int(F.MAP_WIDTH_FILE_OFFSET) &&
                mapRow(it) < dat.int(F.MAP_HEIGHT_FILE_OFFSET)
            },
          ) {
            "Brush cells must be inside active map bounds"
          }
          val changedSlots = slots.filter { slot ->
            val p = F.TILE_RECORDS_FILE_OFFSET + slot * F.TILE_RECORD_SIZE
            (command.terrain != null && command.terrain != dat.u16(p)) ||
              (command.overlay != null && command.overlay != dat.u16(p + 2)) ||
              (command.road != null && command.road != dat.u16(p + 4))
          }
          if (command.terrain in setOf(752, 755) || command.overlay in 728..739)
            require(
              changedSlots.all { dat.u16(F.OCCUPANCY_RECORDS_FILE_OFFSET + 2 * it) == 65535 },
            ) {
              "A site cannot overlap an entity"
            }
          if (command.terrain in setOf(707, 711, 752, 755) || command.overlay in 728..739)
            require(changedSlots.all { dat.u8(F.TRAP_MASK_RECORDS_FILE_OFFSET + it) == 0 }) {
              "A site cannot overlap a trap"
            }
          changedSlots.forEach { slot ->
            val p = F.TILE_RECORDS_FILE_OFFSET + slot * 14
            val oldTerrain = dat.u16(p)
            val oldOverlay = dat.u16(p + 2)
            command.terrain?.let { dat.put(p, 2, it) }
            command.overlay?.let { dat.put(p + 2, 2, it) }
            command.road?.let { dat.put(p + 4, 2, it) }
            // Tile +6/+10 are transient path-search costs/flags; any surface edit invalidates them.
            dat.fill(0, p + 6, p + 14)
            val terrain = dat.u16(p)
            val overlay = dat.u16(p + 2)
            for ((kind, old, new) in
              listOf(
                Triple("swiatynia", oldOverlay in 728..739, overlay in 728..739),
                Triple("skarb", oldTerrain in setOf(752, 755), terrain in setOf(752, 755)),
                Triple("zamek_place", oldTerrain in setOf(707, 711), terrain in setOf(707, 711)),
              )) {
              if (old != new) sites += FacDocument.SiteEdit(kind, slot, new)
            }
          }
          if (sites.isNotEmpty()) fac = originalRules.sites(sites).toByteArray()
          if (changedSlots.isNotEmpty())
            for (army in 0 until 500) if (armyActive(dat, army))
              dat.fill(0, armyOffset(army) + 316, armyOffset(army) + 720)
          slots.firstOrNull()?.let { RecordId(RecordKind.TILE, it) }
        }
        is EditCommand.SetTrap ->
          apply(EditCommand.SetTraps(listOf(command.slot), command.ownerMask))
        is EditCommand.SetTraps -> {
          require(command.slots.all { it in 0 until 10000 })
          requireTrapOwners(command.ownerMask)
          require(
            command.slots.all {
              mapColumn(it) < dat.int(F.MAP_WIDTH_FILE_OFFSET) &&
                mapRow(it) < dat.int(F.MAP_HEIGHT_FILE_OFFSET)
            },
          ) {
            "Trap cells must be inside active map bounds"
          }
          if (command.ownerMask != 0)
            require(
              command.slots.all { dat.u16(F.OCCUPANCY_RECORDS_FILE_OFFSET + 2 * it) == 65535 },
            ) {
              "A trap cannot overlap an entity"
            }
          if (command.ownerMask != 0) command.slots.forEach(::requireTrapGround)
          val sites =
            command.slots.distinct().map { slot ->
              dat[F.TRAP_MASK_RECORDS_FILE_OFFSET + slot] = command.ownerMask.toByte()
              FacDocument.SiteEdit("pulapka", slot, command.ownerMask != 0)
            }
          updateRules { it.sites(sites) }
          command.slots.firstOrNull()?.let { RecordId(RecordKind.TILE, it) }
        }
      }

    private fun requireTrapOwners(mask: Int) {
      require(mask in 0..31) { "Trap owner mask uses five player bits" }
      val activeMask =
        (0..4)
          .filter { dat.int(playerOffset(it)) != 0 }
          .fold(0) { value, slot -> value or (1 shl slot) }
      require(mask and activeMask.inv() == 0) {
        "Trap owner mask must reference active players only"
      }
    }

    private fun requireTrapGround(slot: Int) {
      val p = F.TILE_RECORDS_FILE_OFFSET + slot * 14
      require(dat.u16(p) in setOf(0, 4) && dat.u16(p + 2) == 65535) {
        "Traps require clear ordinary ground, without foundations, temples or treasure"
      }
    }
  }

  private fun ByteArray.text(offset: Int, length: Int): String {
    val end =
      (offset until offset + length).firstOrNull { this[it] == 0.toByte() } ?: offset + length
    return copyOfRange(offset, end).toString(Charset.forName(encoding))
  }

  private fun ByteArray.writeText(offset: Int, length: Int, value: String) {
    require('\u0000' !in value) { "Names cannot contain NUL" }
    val buffer =
      Charset.forName(encoding)
        .newEncoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .encode(CharBuffer.wrap(value))
    require(buffer.remaining() < length) {
      "Text needs a NUL terminator and must fit in ${length - 1} bytes"
    }
    fill(0, offset, offset + length)
    buffer.get(this, offset, buffer.remaining())
  }

  companion object {
    fun fromDat(
      dat: ByteArray,
      fac: ByteArray? = null,
      encoding: String = "windows-1250",
    ): SaveDocument {
      F.requireValidDatSize(dat.size)
      Charset.forName(encoding)
      return SaveDocument(dat, fac, encoding)
    }

    internal fun fromProject(
      dat: ByteArray,
      fac: ByteArray?,
      encoding: String,
      origin: RandomMapPlan?,
    ) =
      fromDat(dat, fac, encoding).apply {
        state = state.copy(origin = origin)
        saved = state
      }

    /**
     * Only a fresh Classic scenario accepts the generator's fully assembled landscape. Keep manual
     * brush IDs restricted and never stamp generated terrain over an open save.
     */
    internal fun newRandomScenario(name: String, scenario: ClassicMap): SaveDocument {
      require(name.isNotBlank()) { "Enter a scenario name" }
      val map = scenario.map
      require(map.size == F.MAP_STORAGE_STRIDE)
      val document = newScenario(name)
      val work = document.Transaction(document.state.dat.copyOf(), document.facBytes())
      for (i in map.cells) {
        val slot = toIndex(i / map.size, i % map.size)
        val p = F.TILE_RECORDS_FILE_OFFSET + slot * F.TILE_RECORD_SIZE
        work.dat.put(p, 2, map.terrain(i))
        work.dat.put(p + 2, 2, map.overlay(i))
        work.dat.put(p + 4, 2, map.road(i))
      }
      scenario.startCommands().forEach { work.apply(it) }
      var facts = FacDocument.parse(requireNotNull(work.fac))
      for (id in map.starts.indices) {
        val completed = listOf("zbudowano", "zamek", id.toString())
        facts = facts.replace({ it == completed }, "(zbudowano zamek $id)")
      }
      val sites = buildList {
        for ((kind, places) in
          listOf(
            "zamek_place" to map.sites,
            "skarb" to map.treasures,
            "swiatynia" to map.temples,
          )) {
          for (at in places) add(FacDocument.SiteEdit(kind, toIndex(at.row, at.column), true))
        }
      }
      val label = "Random map · ${scenario.plan.layout} · ${map.seed}"
      document.commit(
        State(work.dat, facts.sites(sites).toByteArray(), document.encoding, label, scenario.plan),
      )
      val errors = document.validate(true).filter { it.severity == IssueSeverity.ERROR }
      require(errors.isEmpty()) { errors.joinToString("\n") { it.message } }
      return document
    }

    fun newScenario(name: String = "New scenario"): SaveDocument {
      val b = ByteArray(F.DAT_SIZE)
      repeat(10000) { slot ->
        val p = 16 + slot * 14
        b.put(p + 2, 2, 65535)
        b.put(p + 4, 2, 65535)
        b.put(F.OCCUPANCY_RECORDS_FILE_OFFSET + 2 * slot, 2, 65535)
      }
      b.put(F.MAP_WIDTH_FILE_OFFSET, 4, 100)
      b.put(F.MAP_HEIGHT_FILE_OFFSET, 4, 100)
      b.put(F.ACTIVE_MISSION_FILE_OFFSET, 4, -1)
      b.put(F.GAME_TURN_COUNTER_FILE_OFFSET, 2, 1)
      for (player in 0..4) {
        val p = playerOffset(player)
        b.put(p + 27, 4, 1)
        b.put(p + 35, 4, 1)
        b.put(p + 39, 4, 1)
        b.put(p + 43, 4, -1)
        b[p + 47] = 1
        b[p + 48] = 1
        repeat(10) { b[p + 1357 + 6 * it] = (-1).toByte() }
      }
      b.put(F.UNKNOWN_PRE_ARMY_GAP_FILE_OFFSET, 4, 1)
      repeat(500) { a -> repeat(10) { b.put(armyOffset(a) + 6 + 31 * it, 2, -1) } }
      repeat(100) { c ->
        val p = buildingOffset(c)
        b[p + 4] = (-1).toByte()
        b.put(p + 16, 2, -1)
        repeat(12) { b.put(p + 18 + 31 * it, 2, -1) }
      }
      b.put(F.PORT_ROW_FILE_OFFSET, 4, -1)
      b.put(F.PORT_COLUMN_FILE_OFFSET, 4, -1)
      return SaveDocument(b, FacDocument.emptyScenario().toByteArray(), "windows-1250").apply {
        state.dat.writeText(0, 16, name)
        repeat(5) { state.dat.writeText(playerOffset(it) + 4, 11, "Player ${it + 1}") }
        state = state.copy(action = "New scenario")
        saved = null
      }
    }

    private fun same(a: State, b: State) =
      a.origin == b.origin &&
        a.encoding == b.encoding &&
        a.dat.contentEquals(b.dat) &&
        (if (a.fac == null) b.fac == null else b.fac != null && a.fac.contentEquals(b.fac))

    private fun playerOffset(slot: Int) = F.PLAYER_RECORDS_FILE_OFFSET + slot * F.PLAYER_RECORD_SIZE

    private fun armyOffset(slot: Int) = F.ARMY_RECORDS_FILE_OFFSET + slot * F.ARMY_RECORD_SIZE

    private fun buildingOffset(slot: Int) =
      F.BUILDING_RECORDS_FILE_OFFSET + slot * F.BUILDING_RECORD_SIZE

    private fun armyActive(b: ByteArray, slot: Int) =
      (0 until 10).any { b.signed16(armyOffset(slot) + 6 + 31 * it) != -1 }

    private fun buildingActive(b: ByteArray, slot: Int) =
      b.u8(buildingOffset(slot) + 4) in 0..3 && b.signed16(buildingOffset(slot) + 16) != -1

    private fun occupant(id: RecordId) =
      if (id.kind == RecordKind.ARMY) id.slot else 0x8000 + id.slot

    fun byteOffset(id: RecordId): Int {
      val count =
        when (id.kind) {
          RecordKind.SAVE,
          RecordKind.OPTIONS -> 1
          RecordKind.TILE -> 10000
          RecordKind.PLAYER -> 5
          RecordKind.ARMY,
          RecordKind.ARMY_UNIT -> 500
          else -> 100
        }
      require(id.slot in 0 until count) { "Invalid physical ${id.kind} slot ${id.slot}" }
      return when (id.kind) {
        RecordKind.SAVE -> 0
        RecordKind.OPTIONS -> F.UNKNOWN_PRE_ARMY_GAP_FILE_OFFSET
        RecordKind.TILE -> F.TILE_RECORDS_FILE_OFFSET + id.slot * 14
        RecordKind.PLAYER -> playerOffset(id.slot)
        RecordKind.ARMY -> armyOffset(id.slot)
        RecordKind.BUILDING -> buildingOffset(id.slot)
        RecordKind.ARMY_UNIT,
        RecordKind.BUILDING_UNIT -> {
          val army = id.kind == RecordKind.ARMY_UNIT
          val unit = requireNotNull(id.unitSlot)
          require(unit in 0 until if (army) 10 else 12)
          (if (army) armyOffset(id.slot) + 6 else buildingOffset(id.slot) + 18) + unit * 31
        }
      }
    }

    fun recordSize(id: RecordId) =
      when (id.kind) {
        RecordKind.SAVE -> F.DAT_SIZE
        RecordKind.OPTIONS -> 27
        RecordKind.TILE -> 14
        RecordKind.PLAYER -> 1423
        RecordKind.ARMY -> 725
        RecordKind.BUILDING -> 467
        else -> 31
      }

    private fun unitRange(id: RecordId) =
      when (id.kind) {
        RecordKind.ARMY -> byteOffset(id) + 6 to 10
        RecordKind.BUILDING -> byteOffset(id) + 18 to 12
        else -> error("Select an army or building")
      }

    private fun units(b: ByteArray, id: RecordId): List<UnitSnapshot> {
      val (base, count) = unitRange(id)
      return (0 until count).mapNotNull { slot ->
        val p = base + slot * 31
        val type = b.signed16(p)
        if (type !in 0..40) null
        else
          UnitSnapshot(
            RecordId(
              if (id.kind == RecordKind.ARMY) RecordKind.ARMY_UNIT else RecordKind.BUILDING_UNIT,
              id.slot,
              slot,
            ),
            type,
            b.u8(p + 9),
            b.u8(p + 11),
            b.u8(p + 8),
            b.u8(p + 10),
            b.u8(p + 12) and 3,
            (b.u8(p + 12) shr 2) and 3,
          )
      }
    }

    private fun resolve(save: Save, id: RecordId): ClashObject {
      byteOffset(id)
      return when (id.kind) {
        RecordKind.SAVE -> save
        RecordKind.OPTIONS -> save.options
        RecordKind.TILE -> save.physicalSlots("tiles")[id.slot]
        RecordKind.PLAYER -> save.physicalSlots("players")[id.slot]
        RecordKind.ARMY -> save.armySlots[id.slot]
        RecordKind.BUILDING -> save.buildingSlots[id.slot]
        RecordKind.ARMY_UNIT -> save.armySlots[id.slot].unitSlots[id.unitSlot!!]
        RecordKind.BUILDING_UNIT -> save.buildingSlots[id.slot].unitSlots[id.unitSlot!!]
      }
    }

    private fun paired(id: RecordId, name: String) =
      !PropertyPolicy.canEditIndependently(id.kind, name)

    // Compatibility table for supported unit types. Types 35–40 are intentionally unsupported for
    // creation.
    private val actionPoints =
      intArrayOf(
        24,
        20,
        20,
        24,
        22,
        36,
        32,
        30,
        32,
        24,
        20,
        24,
        20,
        20,
        16,
        24,
        26,
        26,
        18,
        20,
        26,
        22,
        26,
        22,
        40,
        24,
        34,
        30,
        24,
        32,
        36,
        30,
        30,
        36,
        36,
      )

    private fun initUnit(b: ByteArray, p: Int, type: Int, owner: Int) {
      require(type in actionPoints.indices) { "Unit creation supports types 0–34" }
      b.fill(0, p, p + 31)
      b.put(p, 2, type)
      b[p + 2] = owner.toByte()
      b[p + 8] = actionPoints[type].toByte()
      b[p + 9] = 100
      b[p + 11] = (if (type in 18..30) 6 else 10).toByte()
    }

    private fun reveal(b: ByteArray, row: Int, column: Int, owner: Int) {
      if (owner !in 0..4) return
      for (r in (row - 3).coerceAtLeast(0)..(row + 3).coerceAtMost(99)) for (c in
        (column - 3).coerceAtLeast(0)..(column + 3).coerceAtMost(99)) {
        val p = playerOffset(owner) + 57 + c * 13 + r / 8
        b[p] = (b.u8(p) or (1 shl (r % 8))).toByte()
      }
    }
  }
}

internal fun ByteArray.u8(p: Int) = this[p].toInt() and 255

internal fun ByteArray.u16(p: Int) = u8(p) or (u8(p + 1) shl 8)

internal fun ByteArray.signed16(p: Int) = u16(p).toShort().toInt()

internal fun ByteArray.int(p: Int) = u16(p) or (u16(p + 2) shl 16)

internal fun ByteArray.put(p: Int, length: Int, value: Int) {
  repeat(length) { this[p + it] = (value ushr (8 * it)).toByte() }
}
