package com.lis.clash.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lis.clash.editor.*
import java.awt.Cursor
import java.nio.file.Path

@Composable
fun EditorWindow(
  state: EditorState,
  actions: EditorActions,
  confirmDiscard: Boolean,
  onDiscard: () -> Unit,
  onCancelDiscard: () -> Unit,
  onSaveAndContinue: () -> Unit,
) {
  val dark = state.darkMode ?: isSystemInDarkTheme()
  var inspectorWidth by remember { mutableStateOf(316f) }
  var bottomHeight by remember { mutableStateOf(190f) }
  val create: (String) -> Unit = { state.request = ActionRequest(it, state.selection) }
  StudioTheme(dark, state.artwork.takeIf { state.artworkVisible }, state.language) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
      if (!state.hasDocument) StartupScreen(state, actions, dark) { state.darkMode = !dark }
      else
        BoxWithConstraints {
          val compact = maxWidth < 1180.dp
          LaunchedEffect(state.document) {
            if (
              compact &&
                !state.singleDock &&
                state.selection == null &&
                state.mapPanel == MapPanel.INSPECTOR
            )
              state.inspectorOpen = false
          }
          Column(
            Modifier.fillMaxSize()
              .artTexture(LocalArtwork.current, wood = dark, opacity = if (dark) .12f else .24f),
          ) {
            AppToolbar(state, actions, dark, compact) { state.darkMode = !dark }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (state.page == WorkspacePage.MAP) {
              MapToolbar(state, compact, create)
              if (state.findOpen) MapFindBar(state)
            }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
            Row(Modifier.weight(1f)) {
              if (state.page != WorkspacePage.MAP || !state.singleDock)
                Sidebar(
                  state,
                  compact,
                  Modifier.width(
                      if (!compact) 188.dp
                      else if (state.page == WorkspacePage.MAP) 151.dp else 70.dp,
                    )
                    .fillMaxHeight(),
                )
              Column(Modifier.weight(1f).fillMaxHeight()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                  when (state.page) {
                    WorkspacePage.MAP -> WorldMap(state)
                    WorkspacePage.ARMIES -> EntityTable(state, RecordKind.ARMY, create)
                    WorkspacePage.BUILDINGS -> EntityTable(state, RecordKind.BUILDING, create)
                    WorkspacePage.PLAYERS ->
                      PlayersPage(state) { state.request = ActionRequest("player", it) }
                    WorkspacePage.SCENARIO -> ScenarioPage(state)
                  }
                }
                if (state.bottomOpen) {
                  HorizontalGrip { bottomHeight = (bottomHeight - it).coerceIn(120f, 320f) }
                  DiagnosticsPane(state, Modifier.height(bottomHeight.dp).fillMaxWidth())
                }
              }
              if (state.inspectorOpen) {
                VerticalGrip { inspectorWidth = (inspectorWidth - it).coerceIn(280f, 380f) }
                val panel =
                  Modifier.width(if (compact) 286.dp else inspectorWidth.dp).fillMaxHeight()
                val action: (String, RecordId) -> Unit = { kind, id ->
                  state.request = ActionRequest(kind, id)
                }
                if (state.page == WorkspacePage.MAP) MapDock(state, panel, action)
                else Inspector(state, panel, action)
              }
            }
            StatusBar(state)
          }
        }
    }
    if (state.error != null)
      AlertDialog(
        onDismissRequest = { state.error = null },
        icon = { Icon(Icons.Outlined.ErrorOutline, null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(tr("Unable to complete this action")) },
        text = {
          Box(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
            Text(tr(state.error.orEmpty()))
          }
        },
        confirmButton = { TextButton({ state.error = null }) { Text(tr("Understood")) } },
      )
    if (confirmDiscard && state.hasDocument)
      AlertDialog(
        onDismissRequest = onCancelDiscard,
        title = { Text(tr("Save your changes?")) },
        text = {
          Text(
            if (state.language == UiLanguage.POLISH)
              "Zmiany w dokumencie „${state.snapshot.name}” nie zostały zapisane w projekcie."
            else
              "Your changes to “${state.snapshot.name}” have not been saved to an editor project.",
          )
        },
        confirmButton = {
          Button(
            onSaveAndContinue,
            modifier =
              Modifier.semantics {
                contentDescription = state.language.text("Save project and continue")
              },
          ) {
            Text(tr("Save project"))
          }
        },
        dismissButton = {
          Row {
            TextButton(onCancelDiscard) { Text(tr("Cancel")) }
            TextButton(onDiscard) { Text(tr("Discard")) }
          }
        },
      )
    state.drafts?.let { DraftPicker(state, actions, it) }
    if (state.recoveryPath != null)
      AlertDialog(
        onDismissRequest = { if (!state.busy) state.recoveryPath = null },
        title = { Text(tr("Recover interrupted game save")) },
        text = {
          Text(
            if (state.language == UiLanguage.POLISH)
              "Nie ukończono eksportu do ${state.recoveryPath?.fileName}. Przywróć poprzednie pliki z kopii zapasowych. Jeśli miejsce na zapis było puste, znów będzie puste."
            else
              "An earlier export to ${state.recoveryPath?.fileName} did not finish. Restore the previous files from their recovery backups. If the slot was empty, it will be empty again.",
          )
        },
        confirmButton = {
          Button(actions.recover, enabled = !state.busy) { Text(tr("Restore slot")) }
        },
        dismissButton = {
          TextButton({ state.recoveryPath = null }, enabled = !state.busy) { Text(tr("Cancel")) }
        },
      )
    if (state.creatingScenario) TemplateDialog(state)
    if (state.randomMapOpen) RandomMapDialog(state, actions)
    if (state.editingBounds && state.hasDocument) MapSettingsDialog(state)
    state.report?.let { report -> ScenarioReportDialog(state, report) }
    state.review?.let { review -> ReviewDialog(state, review, actions) }
    state.request?.let { action ->
      if (action.kind == "deleteGroup") GroupDeletion(state) { state.request = null }
      else EditActionDialog(state, action) { state.request = null }
    }
  }
}

@Composable
private fun AppToolbar(
  state: EditorState,
  actions: EditorActions,
  dark: Boolean,
  compact: Boolean,
  toggleTheme: () -> Unit,
) {
  var fileMenu by remember { mutableStateOf(false) }
  Row(
    Modifier.fillMaxWidth()
      .background(MaterialTheme.colorScheme.surface)
      .height(47.dp)
      .padding(horizontal = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    EditorEmblem(compact = true)
    if (!compact)
      Text(
        tr("Clash Save Editor"),
        Modifier.padding(horizontal = 7.dp),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )
    Box {
      TextButton(
        { fileMenu = true },
        enabled = !state.busy,
        modifier = Modifier.height(32.dp).width(43.dp),
        contentPadding = PaddingValues(0.dp),
      ) {
        Text(tr("File"), style = MaterialTheme.typography.labelLarge)
      }
      DropdownMenu(fileMenu, { fileMenu = false }) {
        DropdownMenuItem(
          text = { Text(tr("New scenario")) },
          leadingIcon = { Icon(Icons.Outlined.Add, null) },
          trailingIcon = { Text("Ctrl+N", style = MaterialTheme.typography.labelSmall) },
          onClick = {
            fileMenu = false
            actions.newDocument()
          },
        )
        DropdownMenuItem(
          text = { Text(tr("Random map…")) },
          leadingIcon = { Icon(Icons.Outlined.Casino, null) },
          trailingIcon = { Text("Ctrl+Shift+N", style = MaterialTheme.typography.labelSmall) },
          onClick = {
            fileMenu = false
            state.randomMapOpen = true
          },
        )
        DropdownMenuItem(
          text = { Text(tr("New from template…")) },
          leadingIcon = { Icon(Icons.Outlined.Dashboard, null) },
          onClick = {
            fileMenu = false
            actions.newFromTemplate()
          },
        )
        DropdownMenuItem(
          text = { Text(tr("Open save or project")) },
          leadingIcon = { Icon(Icons.Outlined.FolderOpen, null) },
          trailingIcon = { Text("Ctrl+O", style = MaterialTheme.typography.labelSmall) },
          onClick = {
            fileMenu = false
            actions.open()
          },
        )
        DropdownMenuItem(
          text = { Text(tr("Save project")) },
          leadingIcon = { Icon(Icons.Outlined.Save, null) },
          trailingIcon = { Text("Ctrl+S") },
          onClick = {
            fileMenu = false
            actions.saveProject()
          },
        )
        DropdownMenuItem(
          text = { Text(tr("Export save")) },
          leadingIcon = { Icon(Icons.Outlined.FileUpload, null) },
          onClick = {
            fileMenu = false
            actions.export()
          },
        )
        HorizontalDivider()
        DropdownMenuItem(
          text = { Text(tr("Recover drafts…")) },
          leadingIcon = { Icon(Icons.Outlined.Restore, null) },
          onClick = {
            fileMenu = false
            actions.browseDrafts()
          },
        )
        SectionLabel("RECENT FILES", Modifier.padding(16.dp, 10.dp))
        if (state.recent.isEmpty())
          DropdownMenuItem(text = { Text(tr("No recent files")) }, enabled = false, onClick = {})
        state.recent.forEach { path ->
          DropdownMenuItem(
            text = {
              Column(Modifier.widthIn(max = 360.dp)) {
                Text(
                  Path.of(path).fileName.toString(),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  path,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            },
            onClick = {
              fileMenu = false
              actions.openRecent(path)
            },
          )
        }
      }
    }
    MenuButton("Edit", enabled = !state.busy) { close ->
      DropdownMenuItem(
        text = { Text(tr("Undo")) },
        enabled = state.document.canUndo,
        trailingIcon = { Text("Ctrl+Z") },
        onClick = {
          close()
          state.undo()
        },
      )
      DropdownMenuItem(
        text = { Text(tr("Redo")) },
        enabled = state.document.canRedo,
        trailingIcon = { Text("Ctrl+Y") },
        onClick = {
          close()
          state.redo()
        },
      )
      HorizontalDivider()
      DropdownMenuItem(
        text = { Text(tr("Copy region")) },
        trailingIcon = { Text("Ctrl+C") },
        enabled = state.page == WorkspacePage.MAP && state.region != null,
        onClick = {
          close()
          state.copyArea()
        },
      )
      DropdownMenuItem(
        text = { Text(tr("Paste region")) },
        trailingIcon = { Text("Ctrl+V") },
        enabled = state.clipboard != null,
        onClick = {
          close()
          state.startPaste()
        },
      )
      HorizontalDivider()
      DropdownMenuItem(
        text = { Text(tr("Find on map…")) },
        trailingIcon = { Text("Ctrl+F") },
        onClick = {
          close()
          state.openFind()
        },
      )
      DropdownMenuItem(
        text = { Text(tr("Edit history")) },
        onClick = {
          close()
          state.page = WorkspacePage.MAP
          state.openPanel(MapPanel.HISTORY)
        },
      )
    }
    MenuButton("View") { close ->
      for (page in WorkspacePage.entries) DropdownMenuItem(
        text = { Text(tr(page.label)) },
        leadingIcon = { Icon(page.icon(), null) },
        onClick = {
          close()
          state.page = page
        },
      )
      HorizontalDivider()
      DropdownMenuItem(
        text = { Text(tr("Tool palette")) },
        onClick = {
          close()
          state.page = WorkspacePage.MAP
          state.openPanel(MapPanel.TOOLS)
        },
      )
      LayerMenuItem(
        "Inspector",
        state.inspectorOpen &&
          (state.page != WorkspacePage.MAP || state.mapPanel == MapPanel.INSPECTOR),
      ) {
        if (it) state.openPanel(MapPanel.INSPECTOR) else state.inspectorOpen = false
      }
      if (state.page == WorkspacePage.MAP)
        LayerMenuItem("Single right sidebar", state.singleDock) { state.switchDock(it) }
      LayerMenuItem("Diagnostics", state.bottomOpen) { state.bottomOpen = it }
      HorizontalDivider()
      DropdownMenuItem(
        text = { Text(state.language.alternative.title) },
        leadingIcon = { Icon(Icons.Outlined.Language, tr("Language")) },
        onClick = {
          close()
          state.switchLanguage(actions)
        },
      )
    }
    if (state.page == WorkspacePage.MAP)
      MenuButton("Layers") {
        LayerMenuItem("Terrain", state.showTerrain) { state.showTerrain = it }
        LayerMenuItem("Overlays", state.showOverlays) { state.showOverlays = it }
        LayerMenuItem("Roads & bridges", state.showRoads) { state.showRoads = it }
        LayerMenuItem("Armies", state.showArmies) { state.showArmies = it }
        LayerMenuItem("Buildings", state.showBuildings) { state.showBuildings = it }
        LayerMenuItem("Placement limits", state.placementLayer) { state.placementLayer = it }
        LayerMenuItem("Occupancy", state.showOccupancy) { state.showOccupancy = it }
        LayerMenuItem("Traps", state.showTraps) { state.showTraps = it }
        HorizontalDivider(Modifier.padding(vertical = 5.dp))
        LayerMenuItem("Tile grid", state.showGrid) { state.showGrid = it }
        LayerMenuItem("Minimap", state.minimapVisible) { state.toggleMinimap(it) }

        LayerMenuItem("Numbered rulers", state.showRulers) { state.showRulers = it }
      }
    MenuButton("Tools", enabled = !state.busy) { close ->
      DropdownMenuItem(
        text = { Text(tr("Map size and turn…")) },
        leadingIcon = { Icon(Icons.Outlined.AspectRatio, null) },
        onClick = {
          close()
          state.editingBounds = true
        },
      )
      DropdownMenuItem(
        text = { Text(tr("Scenario balance")) },
        leadingIcon = { Icon(Icons.Outlined.BarChart, null) },
        onClick = {
          close()
          state.openReport(false)
        },
      )
      DropdownMenuItem(
        text = { Text(tr("Save integrity")) },
        leadingIcon = { Icon(Icons.Outlined.Verified, null) },
        onClick = {
          close()
          state.openReport(true)
        },
      )
      HorizontalDivider()
      DropdownMenuItem(
        text = { Text(tr("Compare saves…")) },
        leadingIcon = { Icon(Icons.Outlined.Compare, null) },
        onClick = {
          close()
          actions.compare()
        },
      )
      DropdownMenuItem(
        text = { Text(tr("Review pending changes")) },
        leadingIcon = { Icon(Icons.Outlined.Difference, null) },
        onClick = {
          close()
          actions.pending()
        },
      )
      DropdownMenuItem(
        text = { Text(tr("Check playable save")) },
        onClick = {
          close()
          state.runExportChecks()
        },
      )
      DropdownMenuItem(
        text = { Text(tr("Scenario properties")) },
        onClick = {
          close()
          state.page = WorkspacePage.SCENARIO
        },
      )
      DropdownMenuItem(
        text = { Text(tr("Player setup")) },
        onClick = {
          close()
          state.page = WorkspacePage.PLAYERS
        },
      )
    }
    VerticalDivider(Modifier.height(28.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Column(Modifier.weight(1f).padding(start = 6.dp)) {
      Text(
        state.snapshot.name.ifBlank { state.language.text("Untitled scenario") },
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
      ) {
        Box(
          Modifier.size(5.dp)
            .background(
              if (state.snapshot.dirty) MaterialTheme.colorScheme.tertiary
              else MaterialTheme.colorScheme.primary,
              RoundedCornerShape(3.dp),
            ),
        )
        Text(
          tr(if (state.snapshot.dirty) "Unsaved changes" else "All changes saved"),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    Row {
      StudioIconButton(
        "Undo",
        Icons.AutoMirrored.Outlined.Undo,
        !state.busy && state.document.canUndo,
      ) {
        state.undo()
      }
      StudioIconButton(
        "Redo",
        Icons.AutoMirrored.Outlined.Redo,
        !state.busy && state.document.canRedo,
      ) {
        state.redo()
      }
    }
    OutlinedButton(
      actions.saveProject,
      enabled = !state.busy,
      modifier = Modifier.height(33.dp),
      shape = RoundedCornerShape(4.dp),
      contentPadding = PaddingValues(10.dp, 4.dp),
    ) {
      Icon(Icons.Outlined.Save, null, Modifier.size(17.dp))
      Spacer(Modifier.width(7.dp))
      Text(tr("Save project"))
    }
    Button(
      actions.export,
      enabled = !state.busy,
      modifier = Modifier.height(33.dp),
      shape = RoundedCornerShape(4.dp),
      contentPadding = PaddingValues(10.dp, 4.dp),
    ) {
      Icon(Icons.Outlined.FileUpload, null, Modifier.size(17.dp))
      Spacer(Modifier.width(7.dp))
      Text(tr("Export save"))
    }
    StudioIconButton(
      if (state.inspectorOpen) "Hide inspector" else "Show inspector",
      Icons.AutoMirrored.Outlined.ViewSidebar,
    ) {
      state.inspectorOpen = !state.inspectorOpen
    }
    ArtworkButton(state, actions)
    StudioIconButton(
      if (dark) "Use light theme" else "Use dark theme",
      if (dark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
      onClick = toggleTheme,
    )
  }
}

@Composable
private fun Sidebar(state: EditorState, compact: Boolean, modifier: Modifier) {
  val map = state.page == WorkspacePage.MAP
  val rail = compact && !map
  Column(
    modifier
      .background(NavigationInk)
      .artTexture(LocalArtwork.current, wood = true, opacity = .39f)
      .padding(horizontal = if (compact) 6.dp else 8.dp, vertical = 7.dp),
  ) {
    if (map && state.showMinimap) {
      val camera = state.camera
      Minimap(
        state,
        camera.view.value,
        camera.size.value,
        Modifier.padding(bottom = 6.dp),
        camera::move,
      )
    }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
      WorkspacePage.entries.forEach { page ->
        val active = state.page == page
        val count =
          when (page) {
            WorkspacePage.ARMIES -> state.snapshot.entities.count { it.id.kind == RecordKind.ARMY }
            WorkspacePage.BUILDINGS ->
              state.snapshot.entities.count { it.id.kind == RecordKind.BUILDING }
            WorkspacePage.PLAYERS -> state.snapshot.players.count { it.active }
            else -> null
          }
        Surface(
          onClick = {
            state.page = page
            if (page == WorkspacePage.SCENARIO) state.selection = null
          },
          modifier =
            Modifier.fillMaxWidth().padding(bottom = 2.dp).semantics {
              selected = active
              contentDescription = state.language.text(page.label)
            },
          color =
            if (active) (if (LocalArtwork.current == null) Color(0xFF294C4D) else Color(0xFF784021))
            else Color.Transparent,
          shape = RoundedCornerShape(3.dp),
        ) {
          if (rail)
            Column(
              Modifier.padding(vertical = 11.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              WorkspaceIcon(page, active, compact)
              Text(
                tr(if (page == WorkspacePage.MAP) "Map" else page.label),
                Modifier.padding(top = 5.dp),
                color = if (active) Color.White else NavigationMuted,
                style = MaterialTheme.typography.labelSmall,
              )
            }
          else
            Row(
              Modifier.padding(if (compact) 4.dp else 8.dp, 5.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              WorkspaceIcon(page, active, compact)
              Text(
                tr(page.label),
                Modifier.weight(1f).padding(start = if (compact) 5.dp else 9.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                color =
                  if (active) Color.White
                  else if (LocalArtwork.current != null) NavigationMuted else Color(0xFFCAD8D8),
              )
              if (count != null)
                Text(
                  count.toString(),
                  color = if (active) NavigationActive else NavigationMuted,
                  style = MaterialTheme.typography.labelSmall,
                )
            }
        }
      }
      if (map) ObjectBrowser(state)
      if (!compact && !map && state.page in listOf(WorkspacePage.ARMIES, WorkspacePage.BUILDINGS)) {
        HorizontalDivider(
          Modifier.padding(vertical = 20.dp),
          color = Color.White.copy(alpha = .10f),
        )
        Text(
          tr("PLAYER FILTER"),
          Modifier.padding(12.dp, 0.dp, 0.dp, 10.dp),
          style = MaterialTheme.typography.labelSmall,
          color = NavigationMuted,
        )
        SidebarFilter("All players", state.ownerFilter == null, null) { state.ownerFilter = null }
        state.snapshot.players
          .filter { it.active }
          .forEach { player ->
            SidebarFilter(
              player.name.ifBlank { state.language.text("Player ${player.id.slot}") },
              state.ownerFilter == player.id.slot,
              player.id.slot,
            ) {
              state.ownerFilter = player.id.slot
            }
          }
        if (state.snapshot.players.none { it.active })
          Text(
            tr("No players configured"),
            Modifier.padding(12.dp, 8.dp),
            color = NavigationMuted,
            style = MaterialTheme.typography.bodySmall,
          )
      }
    }
    if (!rail) {
      HorizontalDivider(
        Modifier.padding(vertical = 4.dp),
        color = NavigationMuted.copy(alpha = .35f),
      )
      Text(
        "${state.snapshot.mapWidth} × ${state.snapshot.mapHeight} · ${state.snapshot.entities.size} ${tr("objects")}",
        Modifier.padding(6.dp),
        color = NavigationMuted,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun ObjectBrowser(state: EditorState) {
  val entities = state.snapshot.entities
  HorizontalDivider(Modifier.padding(vertical = 6.dp), color = NavigationMuted.copy(alpha = .35f))
  Text(
    tr("PLACED OBJECTS"),
    Modifier.padding(6.dp, 4.dp),
    style = MaterialTheme.typography.labelSmall,
    color = NavigationMuted,
  )
  for (kind in listOf(RecordKind.ARMY, RecordKind.BUILDING)) {
    val matching =
      remember(entities, state.ownerFilter) {
        entities.filter {
          it.id.kind == kind && (state.ownerFilter == null || state.ownerFilter == it.owner)
        }
      }
    var expanded by remember(state.document) { mutableStateOf(matching.size <= 12) }
    val label = if (kind == RecordKind.ARMY) "Armies" else "Buildings"
    Row(
      Modifier.fillMaxWidth().clickable { expanded = !expanded }.height(26.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        if (expanded) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight,
        null,
        Modifier.size(17.dp),
        tint = NavigationMuted,
      )
      Text(
        "${tr(label)}  ·  ${matching.size}",
        style = MaterialTheme.typography.labelMedium,
        color = NavigationMuted,
      )
    }
    if (expanded) {
      var limit by remember(state.document, state.ownerFilter) { mutableStateOf(30) }
      matching.take(limit).forEach { entity ->
        val id = entity.id
        val title = state.language.entityName(entity)
        Row(
          Modifier.fillMaxWidth()
            .background(
              if (state.selection == id) Color.White.copy(alpha = .15f) else Color.Transparent,
            )
            .clickable { state.showOnMap(id) }
            .semantics {
              contentDescription =
                "${state.language.text("Locate")} ${state.language.text(recordLabel(id))}"
            }
            .padding(start = 12.dp, end = 4.dp)
            .height(25.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          PlayerDot(entity.owner)
          Text(
            title,
            Modifier.weight(1f).padding(horizontal = 5.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White,
          )
          Text(
            "${entity.row},${entity.column}",
            style = MaterialTheme.typography.labelSmall,
            color = NavigationMuted,
          )
        }
      }
      if (limit < matching.size)
        Text(
          tr("Show more"),
          Modifier.fillMaxWidth().clickable { limit += 30 }.padding(7.dp),
          color = NavigationMuted,
          style = MaterialTheme.typography.labelMedium,
        )
    }
  }
}

@Composable
private fun SidebarFilter(label: String, active: Boolean, slot: Int?, onClick: () -> Unit) {
  Row(
    Modifier.fillMaxWidth()
      .clip(RoundedCornerShape(7.dp))
      .background(if (active) Color.White.copy(alpha = .07f) else Color.Transparent)
      .clickable(onClick = onClick)
      .semantics { selected = active }
      .padding(12.dp, 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (slot == null)
      Icon(Icons.Outlined.PeopleOutline, null, Modifier.size(13.dp), tint = NavigationMuted)
    else PlayerDot(slot)
    Text(
      if (slot == null) tr(label) else label,
      Modifier.weight(1f).padding(start = 10.dp),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      style = MaterialTheme.typography.bodySmall,
      color = if (active) Color.White else NavigationMuted,
    )
    if (active) Icon(Icons.Outlined.Check, null, Modifier.size(14.dp), tint = NavigationActive)
  }
}

@Composable
private fun StatusBar(state: EditorState) {
  val issues = state.exportIssues ?: state.snapshot.issues
  HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
  Row(
    Modifier.fillMaxWidth()
      .background(MaterialTheme.colorScheme.surface)
      .height(30.dp)
      .padding(horizontal = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Box(
      Modifier.size(5.dp)
        .background(
          if (state.busy) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
          RoundedCornerShape(3.dp),
        ),
    )
    Text(
      tr(state.notice),
      Modifier.weight(1f),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (state.checkpointError != null) {
      TextButton(
        { state.error = "Recovery failed · ${state.checkpointError}" },
        modifier = Modifier.height(32.dp),
      ) {
        Text(
          tr("Recovery failed"),
          color = MaterialTheme.colorScheme.error,
          style = MaterialTheme.typography.labelSmall,
        )
      }
    } else if (state.snapshot.dirty && state.checkpointRevision == state.snapshot.revision) {
      Text(
        tr("Recovery copy saved"),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
      )
    }
    if (state.selection != null)
      Text(
        tr(recordLabel(state.selection!!)),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    TextButton(
      { state.bottomOpen = !state.bottomOpen },
      contentPadding = PaddingValues(horizontal = 8.dp),
      modifier = Modifier.height(32.dp),
    ) {
      Icon(
        if (issues.isEmpty()) Icons.AutoMirrored.Outlined.FactCheck
        else Icons.Outlined.ErrorOutline,
        null,
        Modifier.size(15.dp),
      )
      Text(
        "${tr("Diagnostics")}${if (issues.isEmpty()) "" else " · ${issues.size}"}",
        Modifier.padding(horizontal = 7.dp),
        style = MaterialTheme.typography.labelSmall,
      )
      Icon(
        if (state.bottomOpen) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess,
        null,
        Modifier.size(15.dp),
      )
    }
  }
}

@Composable
private fun VerticalGrip(onDrag: (Float) -> Unit) {
  val density = LocalDensity.current.density
  Box(
    Modifier.fillMaxHeight()
      .width(5.dp)
      .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR)))
      .pointerInput(density) {
        detectHorizontalDragGestures { change, amount ->
          change.consume()
          onDrag(amount / density)
        }
      },
  ) {
    Box(
      Modifier.align(Alignment.Center)
        .fillMaxHeight()
        .width(1.dp)
        .background(MaterialTheme.colorScheme.outlineVariant),
    )
  }
}

@Composable
private fun HorizontalGrip(onDrag: (Float) -> Unit) {
  val density = LocalDensity.current.density
  Box(
    Modifier.fillMaxWidth()
      .height(5.dp)
      .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.N_RESIZE_CURSOR)))
      .pointerInput(density) {
        detectVerticalDragGestures { change, amount ->
          change.consume()
          onDrag(amount / density)
        }
      },
  ) {
    Box(
      Modifier.align(Alignment.Center)
        .fillMaxWidth()
        .height(1.dp)
        .background(MaterialTheme.colorScheme.outlineVariant),
    )
  }
}
