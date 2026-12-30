package com.lis.clash.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lis.clash.editor.*
import com.lis.clash.mapColumn
import com.lis.clash.mapRow
import com.lis.clash.toIndex
import java.nio.file.Path
import java.util.prefs.Preferences

enum class WorkspacePage(val label: String, val symbol: String) {
  MAP("World map", "◈"),
  ARMIES("Armies", "⚑"),
  BUILDINGS("Buildings", "▥"),
  PLAYERS("Players", "◉"),
  SCENARIO("Scenario", "☷"),
}

internal enum class MapPanel {
  TOOLS,
  INSPECTOR,
  HISTORY,
}

enum class MapTool(val label: String) {
  SELECT("Select / pan"),
  TERRAIN("Paint terrain"),
  OVERLAY("Paint overlay"),
  ROAD("Paint road"),
  TRAP("Place traps"),
}

/** Shared by close, open and new so a cancelled save never performs the pending action. */
internal class UnsavedChangesGuard {
  private var pendingAction by mutableStateOf<(() -> Unit)?>(null)
  val confirmationRequired: Boolean
    get() = pendingAction != null

  fun request(dirty: Boolean, action: () -> Unit) {
    if (dirty) pendingAction = action else action()
  }

  fun cancel() {
    pendingAction = null
  }

  fun discard() {
    val action = pendingAction
    pendingAction = null
    action?.invoke()
  }

  fun saveAndContinue(save: (() -> Unit) -> Unit) {
    val action = pendingAction ?: return
    pendingAction = null
    save(action)
  }
}

internal const val READY_NOTICE = "Ready · Open a save or build a new scenario"

class EditorState(initial: SaveDocument? = null) {
  // The first composition that sees a document must also see its own prepared snapshot.
  private class OpenDocument(val document: SaveDocument, initialSnapshot: DocumentSnapshot) {
    var snapshot by mutableStateOf(initialSnapshot)
  }

  private var active by mutableStateOf(initial?.let { OpenDocument(it, it.snapshot()) })
  private val current: OpenDocument
    get() = checkNotNull(active) { "No document is open" }

  internal var exportBaseline = initial?.detachedCopy()
    private set

  internal var baselineLabel = "Session start"
    private set

  internal var drafts by mutableStateOf<List<ProjectDraft.Entry>?>(null)
  internal var draft: ProjectDraft? = null
  internal var checkpointRevision by mutableStateOf<Long?>(null)
  internal var checkpointError by mutableStateOf<String?>(null)

  internal fun releaseDraft(discard: Boolean) {
    val session = draft ?: return
    draft = null
    checkpointRevision = null
    checkpointError = null
    try {
      if (discard) session.discard() else session.close()
    } catch (failure: Exception) {
      error = "Unable to close the recovery file · ${failure.message}"
    }
  }

  internal fun restoreDraft(restored: ProjectDraft.Restored, prepared: DocumentSnapshot) {
    install(restored.document, preparedSnapshot = prepared)
    draft = restored.draft
    checkpointRevision = prepared.revision
    baselineLabel = "Recovered draft"
    notice = "Draft recovered · Choose Save project to keep your work"
  }

  internal var review by mutableStateOf<ComparisonReview?>(null)
  internal var creatingScenario by mutableStateOf(false)
  internal var randomMapOpen by mutableStateOf(false)
  internal var lastRandomMap by mutableStateOf(initial?.randomMapPlan?.let { RandomSettings(it) })
  internal var editingBounds by mutableStateOf(false)
  internal var report by mutableStateOf<ScenarioReport?>(null)
  internal var reportIntegrity by mutableStateOf(false)

  internal fun openReport(integrity: Boolean) {
    if (!busy && hasDocument) {
      reportIntegrity = integrity
      report = document.scenarioReport()
    }
  }

  internal fun exported(path: Path) {
    exportBaseline = document.detachedCopy()
    baselineLabel = "Last export · ${path.fileName}"
  }

  val hasDocument: Boolean
    get() = active != null

  val document: SaveDocument
    get() = current.document

  val snapshot: DocumentSnapshot
    get() = current.snapshot

  private var primary by mutableStateOf<RecordId?>(null)
  private var group by mutableStateOf(emptySet<RecordId>())
  internal var region by mutableStateOf<MapRegion?>(null)
    private set

  internal var marquee by mutableStateOf(false)
    private set

  internal var clipboard by mutableStateOf<MapFragment?>(null)
    private set

  internal var pasting by mutableStateOf(false)
    private set

  internal fun copyArea() {
    val area = region ?: return
    if (busy || !hasDocument) return
    try {
      val copy =
        document.copyRegion(
          area.top,
          area.left,
          area.columns,
          area.rows,
          MapFragment.Layers(showTerrain, showOverlays, showRoads, showTraps),
          visibleFormations().map { it.id }.toSet(),
        )
      tool = MapTool.SELECT
      clipboard = copy
      notice =
        "Copied ${area.columns} × ${area.rows} tiles and ${copy.entities.size} formations · Ctrl+V to paste"
    } catch (failure: Exception) {
      error = failure.message ?: failure.javaClass.simpleName
    }
  }

  internal fun startPaste() {
    if (busy || !hasDocument || clipboard == null) return
    page = WorkspacePage.MAP
    tool = MapTool.SELECT
    pasting = true
    notice = "Click the top left of an empty area · Esc to finish"
  }

  internal fun pasteAt(slot: Int) {
    val copy = clipboard ?: return
    if (busy || !pasting) return
    try {
      val ids = document.pasteRegion(copy, mapRow(slot), mapColumn(slot))
      val end = slot + toIndex(copy.rows - 1, copy.columns - 1)
      refresh(
        "Pasted ${copy.columns} × ${copy.rows} at ${mapRow(slot)},${mapColumn(slot)} · Esc to finish",
      )
      selectGroup(ids.toSet(), MapRegion(slot, end), open = false)
    } catch (failure: Exception) {
      notice = failure.message ?: failure.javaClass.simpleName
    }
  }

  internal var stamp by mutableStateOf<PlacementStamp?>(null)
    private set

  internal var gesture by mutableStateOf(0)
    private set

  internal var placementPlayer by mutableStateOf<Int?>(null)
  internal var paletteObjects by mutableStateOf(false)
  internal val selectedIds: Set<RecordId>
    get() =
      if (group.isEmpty())
        setOfNotNull(
          primary?.takeIf { it.kind == RecordKind.ARMY || it.kind == RecordKind.BUILDING },
        )
      else group

  var selection: RecordId?
    get() = primary
    set(value) {
      primary = value
      group = emptySet()
      region = null
    }

  internal fun selectGroup(ids: Set<RecordId>, area: MapRegion? = null, open: Boolean = true) {
    group = ids
    primary = ids.firstOrNull() ?: area?.let { RecordId(RecordKind.TILE, it.first) }
    region = area
    if (open && primary != null) openPanel(MapPanel.INSPECTOR)
  }

  internal fun startMarquee() {
    tool = MapTool.SELECT
    marquee = true
    notice = "Drag a rectangle to select tiles and formations"
  }

  internal fun startStamp(next: PlacementStamp) {
    tool = MapTool.SELECT
    placementPlayer = next.owner
    paletteObjects = true
    stamp = next
    ownerFilter = ownerFilter?.takeIf { it == next.owner }
    if (next.army) showArmies = true else showBuildings = true
    openPanel(MapPanel.TOOLS)
    notice = "Place ${next.name} · Click to place, Esc to finish"
  }

  var page by mutableStateOf(WorkspacePage.MAP)
  var query by mutableStateOf("")
  var ownerFilter by mutableStateOf<Int?>(null)
  internal var mapPanel by mutableStateOf(MapPanel.INSPECTOR)
  internal var camera by mutableStateOf(MapCamera())
  internal var request by mutableStateOf<ActionRequest?>(null)
  var showRulers by mutableStateOf(true)
  private var chosenTool by mutableStateOf(MapTool.SELECT)
  var tool: MapTool
    get() = chosenTool
    set(value) {
      chosenTool = value
      gesture++
      pasting = false
      stamp = null
      marquee = false
      if (value != MapTool.SELECT) {
        paletteObjects = false
        openPanel(MapPanel.TOOLS)
      }
    }

  internal fun openPanel(panel: MapPanel) {
    inspectorOpen = true
    mapPanel = panel
  }

  internal fun historyAt(index: Int) {
    if (!busy && hasDocument) {
      document.goToHistory(index)
      refresh("History · ${document.history().first { it.current }.label}")
    }
  }

  var paintValue by mutableStateOf("0")
  internal var brushMode by mutableStateOf(BrushMode.DRAW)
  var brushSize by mutableStateOf(1)
  internal var brushShape by mutableStateOf(BrushShape.SQUARE)
  var projectPath by mutableStateOf<Path?>(null)
  var sourcePath by mutableStateOf<Path?>(null)
  var busy by mutableStateOf(false)
  var error by mutableStateOf<String?>(null)
  var recoveryPath by mutableStateOf<Path?>(null)
  var notice by mutableStateOf(READY_NOTICE)
  var bottomOpen by mutableStateOf(false)
  var bottomTab by mutableStateOf(0)
  var exportIssues by mutableStateOf<List<ValidationIssue>?>(null)
  internal var findOpen by mutableStateOf(false)
  internal var findSequence by mutableStateOf(0)
  internal var mapSearch by mutableStateOf("")
  internal var placementLayer by mutableStateOf(false)
  internal var singleDock by mutableStateOf(false)

  internal fun switchDock(single: Boolean) {
    if (single) {
      inspectorOpen = true
      showMinimap = true
    }
    singleDock = single
  }

  internal val minimapVisible
    get() = showMinimap && (!singleDock || inspectorOpen)

  internal fun toggleMinimap(show: Boolean) {
    if (show && singleDock) inspectorOpen = true
    showMinimap = show
  }

  var showMinimap by mutableStateOf(true)
  var minimapForces by mutableStateOf(false)
  var showGrid by mutableStateOf(false)
  var showTerrain by mutableStateOf(true)
  var showArmies by mutableStateOf(true)
  var showBuildings by mutableStateOf(true)
  var showRoads by mutableStateOf(true)
  var showOccupancy by mutableStateOf(false)
  val showEntities: Boolean
    get() = showArmies || showBuildings

  var showOverlays by mutableStateOf(true)
  var showTraps by mutableStateOf(true)
  var darkMode by mutableStateOf<Boolean?>(null)
  internal var language by mutableStateOf(UiLanguage.ENGLISH)
  internal var artwork by mutableStateOf<ClashArtwork?>(null)
  internal val hasInstaller
    get() = artwork != null

  internal var rememberInstaller by mutableStateOf(true)
  internal var installProgress by mutableStateOf(0)
  internal var setupError by mutableStateOf<String?>(null)
  internal var loadingArtwork by mutableStateOf(false)
  internal var artworkVisible by mutableStateOf(true)
  var inspectorOpen by mutableStateOf(true)
  var mapFocusRequest by mutableStateOf<RecordId?>(null)
  var mapFocusSequence by mutableStateOf(0)
  var recent by mutableStateOf(readRecent())
    private set

  fun refresh(message: String? = null) {
    val opened = current
    val previous = opened.snapshot
    val nextSnapshot = opened.document.snapshot()
    // Saving a project or exporting a slot updates the status, not the validated content.
    if (previous.revision != nextSnapshot.revision) {
      exportIssues = null
      review = null
      report = null
    }
    if (
      previous.mapWidth != nextSnapshot.mapWidth || previous.mapHeight != nextSnapshot.mapHeight
    ) {
      selection = null
      camera.fit.value = true
      tool = MapTool.SELECT
    }
    opened.snapshot = nextSnapshot
    if (!nextSnapshot.dirty) releaseDraft(discard = true)
    if (message != null) notice = message
  }

  fun install(
    value: SaveDocument,
    source: Path? = null,
    project: Path? = null,
    preparedSnapshot: DocumentSnapshot? = null,
    rememberSource: Boolean = true,
  ) {
    val opened = OpenDocument(value, preparedSnapshot ?: value.snapshot())
    val baseline = value.detachedCopy()
    creatingScenario = false
    randomMapOpen = false
    value.randomMapPlan?.let { lastRandomMap = RandomSettings(it) }
    editingBounds = false
    report = null
    exportBaseline = baseline
    baselineLabel = source?.fileName?.toString() ?: "New scenario"
    review = null
    sourcePath = source
    projectPath = project
    selection = null
    camera = MapCamera()
    placementPlayer = null
    clipboard = null
    findOpen = false
    mapSearch = ""
    paletteObjects = false
    request = null
    tool = MapTool.SELECT
    brushMode = BrushMode.DRAW
    brushSize = 1
    brushShape = BrushShape.SQUARE
    ownerFilter = null
    query = ""
    page = WorkspacePage.MAP
    mapFocusRequest = null
    mapFocusSequence = 0
    bottomOpen = false
    exportIssues = null
    mapPanel = if (opened.snapshot.players.any { it.active }) MapPanel.TOOLS else MapPanel.INSPECTOR
    inspectorOpen = true
    error = null
    drafts = null
    releaseDraft(discard = true)
    recoveryPath = null
    notice =
      if (source != null) "Opened ${source.fileName}"
      else "New scenario · Place armies and buildings to prepare your world"
    active = opened
    if (source != null && rememberSource) rememberPath(source)
  }

  internal fun installTemplate(value: SaveDocument, prepared: DocumentSnapshot) {
    install(value, preparedSnapshot = prepared)
    exportBaseline = SaveDocument.newScenario(prepared.name)
    baselineLabel = "Blank map"
    notice = "Starting layout ready · ${prepared.entities.size} formations"
  }

  internal fun completeRecovery(path: Path, restored: Pair<SaveDocument, DocumentSnapshot>?) {
    recoveryPath = null
    if (restored == null) {
      notice = "Recovery complete · This slot had no previous DAT to open"
    } else {
      install(restored.first, path, preparedSnapshot = restored.second)
      notice = "Previous save restored · Recovery backups retained"
    }
  }

  fun execute(command: EditCommand, message: String = "Edit applied") {
    if (busy || !hasDocument) return
    try {
      val result = document.execute(command)
      if (result != null && command !is EditCommand.SetProperty) selection = result
      refresh(message)
    } catch (failure: Exception) {
      error = failure.message ?: failure.javaClass.simpleName
    }
  }

  internal fun executeGroup(commands: List<EditCommand>, message: String): Boolean {
    if (busy || !hasDocument || commands.isEmpty()) return false
    return try {
      document.executeAll(commands, message)
      refresh(message)
      true
    } catch (failure: Exception) {
      error = failure.message ?: failure.javaClass.simpleName
      false
    }
  }

  fun undo() {
    if (!busy && hasDocument && document.undo()) refresh("Edit undone")
  }

  fun redo() {
    if (!busy && hasDocument && document.redo()) refresh("Edit restored")
  }

  fun select(id: RecordId, navigate: Boolean = false) {
    selection = id
    openPanel(MapPanel.INSPECTOR)
    if (navigate)
      page =
        when (id.kind) {
          RecordKind.PLAYER -> WorkspacePage.PLAYERS
          RecordKind.ARMY,
          RecordKind.ARMY_UNIT -> WorkspacePage.ARMIES
          RecordKind.BUILDING,
          RecordKind.BUILDING_UNIT -> WorkspacePage.BUILDINGS
          RecordKind.SAVE,
          RecordKind.OPTIONS -> WorkspacePage.SCENARIO
          else -> WorkspacePage.MAP
        }
  }

  internal fun inspectRecord(id: RecordId) {
    review = null
    when (id.kind) {
      RecordKind.TILE ->
        if (
          mapRow(id.slot) in 0 until snapshot.mapHeight &&
            mapColumn(id.slot) in 0 until snapshot.mapWidth
        )
          showOnMap(id)
        else select(id, true)
      RecordKind.ARMY,
      RecordKind.ARMY_UNIT,
      RecordKind.BUILDING,
      RecordKind.BUILDING_UNIT ->
        if (physicalSelectionExists(id, snapshot)) showOnMap(id)
        else {
          val parent =
            RecordId(
              if (id.kind == RecordKind.ARMY_UNIT) RecordKind.ARMY else RecordKind.BUILDING,
              id.slot,
            )
          if (id.unitSlot != null && physicalSelectionExists(parent, snapshot)) showOnMap(parent)
          else {
            select(id, true)
            bottomTab = 2
            bottomOpen = true
          }
        }
      else -> select(id, true)
    }
  }

  fun showOnMap(id: RecordId) {
    tool = MapTool.SELECT
    select(id)
    val kind =
      when (id.kind) {
        RecordKind.ARMY_UNIT -> RecordKind.ARMY
        RecordKind.BUILDING_UNIT -> RecordKind.BUILDING
        else -> id.kind
      }
    snapshot.entities
      .find { it.id.kind == kind && it.id.slot == id.slot }
      ?.let { entity ->
        if (ownerFilter != null && ownerFilter != entity.owner) ownerFilter = null
        if (kind == RecordKind.ARMY) showArmies = true else showBuildings = true
      }
    page = WorkspacePage.MAP
    mapFocusRequest = id
    mapFocusSequence++
  }

  fun runExportChecks(): List<ValidationIssue> {
    val issues = document.validate(forExport = true)
    exportIssues = issues
    bottomOpen = true
    bottomTab = 0
    return issues
  }

  fun rememberPath(path: Path) {
    recent = (listOf(path.toAbsolutePath().toString()) + recent).distinct().take(8)
    runCatching { preferences().put("recent", recent.joinToString("\n")) }
  }

  companion object {
    private fun preferences() = Preferences.userNodeForPackage(EditorState::class.java)

    private fun readRecent(): List<String> = runCatching {
      preferences().get("recent", "").split('\n').filter { it.isNotBlank() }
    }
      .getOrDefault(emptyList())
  }
}

fun recordLabel(id: RecordId): String =
  when (id.kind) {
    RecordKind.SAVE -> "Scenario"
    RecordKind.OPTIONS -> "Game options"
    RecordKind.TILE -> "Tile ${mapRow(id.slot)}, ${mapColumn(id.slot)}"
    RecordKind.PLAYER -> "Player ${id.slot}"
    RecordKind.ARMY -> "Army #${id.slot}"
    RecordKind.BUILDING -> "Building #${id.slot}"
    RecordKind.ARMY_UNIT -> "Army #${id.slot} · Unit ${id.unitSlot}"
    RecordKind.BUILDING_UNIT -> "Building #${id.slot} · Unit ${id.unitSlot}"
  }

fun recordByteRange(id: RecordId?): IntRange =
  when (id?.kind) {
    RecordKind.OPTIONS -> 147163 until 147190
    RecordKind.TILE -> (16 + id.slot * 14).let { it until it + 14 }
    RecordKind.PLAYER -> (140040 + id.slot * 1423).let { it until it + 1423 }
    RecordKind.ARMY -> (147190 + id.slot * 725).let { it until it + 725 }
    RecordKind.BUILDING -> (509690 + id.slot * 467).let { it until it + 467 }
    RecordKind.ARMY_UNIT ->
      (147190 + id.slot * 725 + 6 + (id.unitSlot ?: 0) * 31).let { it until it + 31 }
    RecordKind.BUILDING_UNIT ->
      (509690 + id.slot * 467 + 18 + (id.unitSlot ?: 0) * 31).let { it until it + 31 }
    else -> 0 until 16
  }

fun physicalSelectionExists(id: RecordId, snapshot: DocumentSnapshot): Boolean =
  when (id.kind) {
    RecordKind.SAVE,
    RecordKind.OPTIONS -> true
    RecordKind.TILE -> id.slot in 0 until 10000
    RecordKind.PLAYER -> snapshot.players.any { it.id == id }
    RecordKind.ARMY,
    RecordKind.BUILDING -> snapshot.entities.any { it.id == id }
    RecordKind.ARMY_UNIT,
    RecordKind.BUILDING_UNIT -> snapshot.entities.any { entity -> entity.units.any { it.id == id } }
  }
