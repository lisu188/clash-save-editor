package com.lis.clash.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lis.clash.editor.*
import com.lis.clash.mapColumn
import com.lis.clash.mapRow
import com.lis.clash.toIndex

internal fun EditorState.nativeView() {
  val target = selection
  val entity = snapshot.entities.firstOrNull { it.id == target } ?: snapshot.entities.firstOrNull()
  val anchor =
    if (target?.kind == RecordKind.TILE) target.slot else entity?.let { toIndex(it.row, it.column) }
  val column = anchor?.let { mapColumn(it) + .5f } ?: snapshot.mapWidth.coerceIn(1, 100) / 2f
  val row = anchor?.let { mapRow(it) + .5f } ?: snapshot.mapHeight.coerceIn(1, 100) / 2f
  val canvas = camera.size.value
  camera.move(MapViewport(64f, canvas.width / 2f - column * 64, canvas.height / 2f - row * 64))
}

@Composable
internal fun MenuButton(
  label: String,
  icon: ImageVector? = null,
  enabled: Boolean = true,
  content: @Composable ColumnScope.(() -> Unit) -> Unit,
) {
  var opened by remember(enabled) { mutableStateOf(false) }
  Box {
    TextButton(
      onClick = { opened = true },
      enabled = enabled,
      modifier = Modifier.height(32.dp).defaultMinSize(minWidth = 1.dp),
      contentPadding = PaddingValues(horizontal = 7.dp),
    ) {
      if (icon != null) Icon(icon, null, Modifier.padding(end = 5.dp).size(16.dp))
      Text(tr(label), style = MaterialTheme.typography.labelLarge, maxLines = 1)
      if (icon != null) Icon(Icons.Outlined.ArrowDropDown, null, Modifier.size(15.dp))
    }
    DropdownMenu(opened, { opened = false }, modifier = Modifier.widthIn(min = 205.dp)) {
      content { opened = false }
    }
  }
}

@Composable
internal fun ToolbarDivider() {
  VerticalDivider(
    Modifier.padding(horizontal = 4.dp).height(22.dp),
    color = MaterialTheme.colorScheme.outlineVariant,
  )
}

@Composable
internal fun MapToolbar(state: EditorState, compact: Boolean, onCreate: (String) -> Unit) {
  val camera = state.camera
  val viewport by camera.view
  val art = LocalArtwork.current
  var placementMenu by remember(state.busy) { mutableStateOf(false) }
  Row(
    Modifier.fillMaxWidth()
      .background(MaterialTheme.colorScheme.surfaceContainerLow)
      .height(39.dp)
      .padding(horizontal = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    MapIconButton(
      Icons.Outlined.NearMe,
      "Select and pan",
      !state.busy,
      state.tool == MapTool.SELECT && state.stamp == null && !state.marquee && !state.pasting,
    ) {
      state.cancelMapTool()
    }
    MapIconButton(Icons.Outlined.SelectAll, "Select rectangle", !state.busy, state.marquee) {
      state.startMarquee()
    }
    MapIconButton(Icons.Outlined.ContentCopy, "Copy region", !state.busy && state.region != null) {
      state.copyArea()
    }
    MapIconButton(
      Icons.Outlined.ContentPaste,
      "Paste region",
      !state.busy && state.clipboard != null,
      state.pasting,
    ) {
      state.startPaste()
    }
    MapIconButton(
      Icons.Outlined.Fort,
      "Object palette",
      !state.busy,
      state.paletteObjects && state.mapPanel == MapPanel.TOOLS && state.inspectorOpen,
    ) {
      state.tool = MapTool.SELECT
      state.paletteObjects = true
      state.openPanel(MapPanel.TOOLS)
    }
    MenuButton("Paint", Icons.Outlined.Brush, !state.busy) { close ->
      MapTool.entries
        .filter { it != MapTool.SELECT }
        .forEach { tool ->
          DropdownMenuItem(
            text = { Text(tr(tool.label)) },
            leadingIcon = { Icon(tool.mapIcon(), null, Modifier.size(20.dp)) },
            onClick = {
              if (state.tool != tool)
                state.paintValue =
                  if (tool == MapTool.TRAP) state.defaultTrapBrushValue()
                  else mapBrushes.first { it.tool == tool }.value
              state.tool = tool
              close()
            },
          )
        }
    }
    Box {
      TextButton(
        { placementMenu = true },
        enabled = !state.busy && state.snapshot.players.any { it.active },
        contentPadding = PaddingValues(horizontal = 6.dp),
      ) {
        Icon(Icons.Outlined.Add, null, Modifier.size(17.dp))
        Text(tr("Place"), style = MaterialTheme.typography.labelLarge)
        Icon(Icons.Outlined.ArrowDropDown, null, Modifier.size(15.dp))
      }
      DropdownMenu(placementMenu, { placementMenu = false }) {
        DropdownMenuItem(
          text = { Text(tr("Starting army")) },
          leadingIcon = { Icon(Icons.Outlined.Flag, null) },
          onClick = {
            placementMenu = false
            onCreate("army")
          },
        )
        DropdownMenuItem(
          text = { Text(tr("Building")) },
          leadingIcon = { Icon(Icons.Outlined.Apartment, null) },
          onClick = {
            placementMenu = false
            onCreate("building")
          },
        )
      }
    }
    ToolbarDivider()
    MapPlayerFilter(state)
    if (!compact) {
      for (player in state.snapshot.players.filter { it.active }) {
        val slot = player.id.slot
        val flag = art?.flags?.get(slot)
        val active = state.ownerFilter == slot
        Box(
          Modifier.size(29.dp)
            .background(
              if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
            )
            .clickable(enabled = !state.busy) { state.ownerFilter = if (active) null else slot }
            .semantics {
              contentDescription =
                if (state.language == UiLanguage.POLISH) "Filtr gracza $slot · ${player.name}"
                else "Filter player $slot · ${player.name}"
              selected = active
            },
          contentAlignment = Alignment.Center,
        ) {
          if (flag != null)
            Image(flag, null, Modifier.size(21.dp), filterQuality = FilterQuality.None)
          else
            Icon(
              Icons.Outlined.Flag,
              null,
              Modifier.size(20.dp),
              tint = playerColors.getOrElse(slot) { MaterialTheme.colorScheme.primary },
            )
        }
      }
    }
    ToolbarDivider()
    MapIconButton(
      Icons.Outlined.Search,
      "Find on map",
      !state.busy,
      state.findOpen,
    ) {
      state.openFind()
    }
    MapIconButton(
      Icons.Outlined.Block,
      if (state.placementLayer) "Hide placement limits" else "Show placement limits",
      active = state.placementLayer,
    ) {
      state.placementLayer = !state.placementLayer
    }
    MapIconButton(
      Icons.Outlined.GridOn,
      if (state.showGrid) "Hide tile grid" else "Show tile grid",
      active = state.showGrid,
    ) {
      state.showGrid = !state.showGrid
    }
    MapIconButton(
      Icons.Outlined.Straighten,
      if (state.showRulers) "Hide rulers" else "Show rulers",
      active = state.showRulers,
    ) {
      state.showRulers = !state.showRulers
    }
    MapIconButton(
      Icons.Outlined.Map,
      if (state.minimapVisible) "Hide minimap" else "Show minimap",
      active = state.minimapVisible,
    ) {
      state.toggleMinimap(!state.minimapVisible)
    }
    MapIconButton(
      Icons.Outlined.VerticalSplit,
      if (state.singleDock) "Restore left sidebar" else "Single right sidebar",
      active = state.singleDock,
    ) {
      state.switchDock(!state.singleDock)
    }
    Spacer(Modifier.weight(1f))
    MapIconButton(Icons.Outlined.Remove, "Zoom out") { camera.zoom(.8f) }
    Text(
      "${(viewport.cellSize / (if(art==null) 8f else 64f) * 100).toInt()}%",
      Modifier.width(42.dp),
      style = MaterialTheme.typography.labelMedium,
      textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
    MapIconButton(Icons.Outlined.Add, "Zoom in") { camera.zoom(1.25f) }
    if (art != null)
      MapIconButton(
        Icons.Outlined.CropFree,
        "Original tile size",
        active = viewport.cellSize == 64f,
      ) {
        state.nativeView()
      }
    MapIconButton(Icons.Outlined.FitScreen, "Fit map to window", active = camera.fit.value) {
      camera.fit.value = true
    }
    ToolbarDivider()
    MapIconButton(
      Icons.Outlined.Palette,
      "Tool palette",
      active = state.inspectorOpen && state.mapPanel == MapPanel.TOOLS,
    ) {
      state.openPanel(MapPanel.TOOLS)
    }
    MapIconButton(
      Icons.Outlined.History,
      "Edit history",
      active = state.inspectorOpen && state.mapPanel == MapPanel.HISTORY,
    ) {
      state.openPanel(MapPanel.HISTORY)
    }
  }
  HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
internal fun BrushValue(state: EditorState) {
  Row(
    Modifier.fillMaxWidth().height(38.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(3.dp),
  ) {
    BrushMenu(state)
    Spacer(Modifier.weight(1f))
    if (state.tool == MapTool.TRAP) TrapBrushControl(state)
    else
      Row(
        Modifier.height(32.dp)
          .width(91.dp)
          .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
          .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          "ID",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        BasicTextField(
          state.paintValue,
          { state.paintValue = it },
          enabled = !state.busy,
          singleLine = true,
          textStyle =
            MaterialTheme.typography.labelMedium.copy(
              color = MaterialTheme.colorScheme.onSurface,
            ),
          cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
          modifier =
            Modifier.weight(1f).padding(start = 8.dp).semantics {
              contentDescription = state.language.text("Tile ID")
            },
        )
      }
    MapIconButton(
      Icons.Outlined.RestartAlt,
      if (state.tool == MapTool.TERRAIN) "Reset ground" else "Erase",
      enabled = !state.busy,
    ) {
      state.paintValue = if (state.tool in listOf(MapTool.TERRAIN, MapTool.TRAP)) "0" else "65535"
    }
  }
}

@Composable
internal fun LayerMenuItem(label: String, value: Boolean, change: (Boolean) -> Unit) {
  DropdownMenuItem(
    text = { Text(tr(label), style = MaterialTheme.typography.bodyMedium) },
    trailingIcon = { Checkbox(value, null, modifier = Modifier.size(22.dp)) },
    onClick = { change(!value) },
  )
}

@Composable
internal fun MapPlayerFilter(state: EditorState) {
  var expanded by remember { mutableStateOf(false) }
  val owner = state.ownerFilter
  val label =
    owner?.let { slot ->
      state.snapshot.players.find { it.id.slot == slot }?.name ?: "Player $slot"
    } ?: tr("All players")
  LaunchedEffect(state.busy) { if (state.busy) expanded = false }
  Box {
    Surface(
      shape = RoundedCornerShape(8.dp),
      color = if (owner == null) Color.Transparent else MaterialTheme.colorScheme.primaryContainer,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(
          onClick = { expanded = true },
          enabled = !state.busy,
          contentPadding = PaddingValues(horizontal = 9.dp),
          modifier =
            Modifier.widthIn(max = 134.dp).semantics {
              contentDescription =
                if (state.language == UiLanguage.POLISH) "Filtr graczy · $label"
                else "Filter map by player: $label"
            },
        ) {
          if (owner == null) Icon(Icons.Outlined.FilterList, null, Modifier.size(17.dp))
          else
            Box(
              Modifier.size(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(playerColors.getOrElse(owner) { MaterialTheme.colorScheme.primary }),
            )
          Text(
            label,
            Modifier.weight(1f, fill = false).padding(start = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Icon(Icons.Outlined.ExpandMore, null, Modifier.size(15.dp))
        }
        if (owner != null)
          StudioIconButton("Clear player filter", Icons.Outlined.Close, enabled = !state.busy) {
            state.ownerFilter = null
          }
      }
    }
    DropdownMenu(
      expanded,
      { expanded = false },
      modifier = Modifier.widthIn(min = 210.dp, max = 280.dp),
    ) {
      DropdownMenuItem(
        text = { Text(tr("All players")) },
        leadingIcon = { Icon(Icons.Outlined.People, null, Modifier.size(20.dp)) },
        trailingIcon = {
          if (owner == null) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp))
        },
        enabled = !state.busy,
        onClick = {
          state.ownerFilter = null
          expanded = false
        },
      )
      state.snapshot.players
        .filter { it.active }
        .forEach { player ->
          DropdownMenuItem(
            text = {
              Column {
                Text(player.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                  tr("Player ${player.id.slot}"),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            },
            leadingIcon = {
              Box(
                Modifier.size(10.dp)
                  .clip(RoundedCornerShape(5.dp))
                  .background(
                    playerColors.getOrElse(player.id.slot) { MaterialTheme.colorScheme.primary },
                  ),
              )
            },
            trailingIcon = {
              if (owner == player.id.slot) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp))
            },
            enabled = !state.busy,
            onClick = {
              state.ownerFilter = player.id.slot
              expanded = false
            },
          )
        }
    }
  }
}

@Composable
private fun MapIconButton(
  icon: ImageVector,
  label: String,
  enabled: Boolean = true,
  active: Boolean = false,
  action: () -> Unit,
) {
  StudioIconButton(
    label,
    icon,
    enabled,
    tint =
      if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
    onClick = action,
  )
}

internal fun EditorState.defaultTrapBrushValue(): String {
  val player =
    snapshot.players.firstOrNull { it.active && it.id.slot == ownerFilter }
      ?: snapshot.players.firstOrNull { it.active }
  return player?.let { (1 shl it.id.slot).toString() } ?: "0"
}

@Composable
private fun TrapBrushControl(state: EditorState) {
  var expanded by remember { mutableStateOf(false) }
  var advanced by remember { mutableStateOf(false) }
  var maskDraft by remember { mutableStateOf("") }
  val players = state.snapshot.players.filter { it.active }
  val player = players.find { state.paintValue.toIntOrNull() == (1 shl it.id.slot) }
  val label = if (state.paintValue == "0") tr("Clear trap") else player?.name ?: tr("Custom mask")
  LaunchedEffect(state.busy) {
    if (state.busy) {
      expanded = false
      advanced = false
    }
  }
  Box {
    OutlinedButton(
      onClick = { expanded = true },
      enabled = !state.busy,
      contentPadding = PaddingValues(horizontal = 8.dp),
      modifier =
        Modifier.widthIn(max = 144.dp).height(34.dp).semantics {
          contentDescription =
            if (state.language == UiLanguage.POLISH) "Właściciel pułapki · $label"
            else "Trap player: $label"
        },
    ) {
      Text(
        label,
        Modifier.weight(1f, fill = false),
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Icon(Icons.Outlined.ExpandMore, null, Modifier.padding(start = 4.dp).size(16.dp))
    }
    DropdownMenu(
      expanded,
      { expanded = false },
      modifier = Modifier.widthIn(min = 210.dp, max = 280.dp),
    ) {
      players.forEach { candidate ->
        DropdownMenuItem(
          text = { Text(candidate.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
          leadingIcon = {
            Box(
              Modifier.size(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(
                  playerColors.getOrElse(candidate.id.slot) { MaterialTheme.colorScheme.primary },
                ),
            )
          },
          trailingIcon = {
            if (candidate == player) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp))
          },
          onClick = {
            state.paintValue = (1 shl candidate.id.slot).toString()
            expanded = false
          },
        )
      }
      DropdownMenuItem(
        text = { Text(tr("Clear trap")) },
        leadingIcon = { Icon(Icons.Outlined.RestartAlt, null, Modifier.size(19.dp)) },
        onClick = {
          state.paintValue = "0"
          expanded = false
        },
      )
      HorizontalDivider(Modifier.padding(vertical = 4.dp))
      DropdownMenuItem(
        text = { Text(tr("Advanced mask")) },
        leadingIcon = { Icon(Icons.Outlined.Tune, null, Modifier.size(19.dp)) },
        onClick = {
          maskDraft = state.paintValue
          expanded = false
          advanced = true
        },
      )
    }
  }
  if (advanced)
    AlertDialog(
      onDismissRequest = { advanced = false },
      title = { Text(tr("Advanced trap mask")) },
      text = {
        Column(Modifier.width(320.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Text(
            tr(
              "Use an exact bit mask when the trap needs more than one player. Each active player occupies its corresponding bit; zero clears the trap.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            maskDraft,
            { maskDraft = it },
            label = { Text(tr("Owner mask")) },
            singleLine = true,
            supportingText = { Text(tr("Whole number from 0 to 31")) },
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            state.paintValue = maskDraft
            advanced = false
          },
          enabled = !state.busy && maskDraft.toIntOrNull()?.let { it in 0..31 } == true,
        ) {
          Text(tr("Use mask"))
        }
      },
      dismissButton = { TextButton(onClick = { advanced = false }) { Text(tr("Cancel")) } },
    )
}

internal fun MapTool.shortLabel(): String =
  when (this) {
    MapTool.SELECT -> "Select"
    MapTool.TERRAIN -> "Terrain"
    MapTool.OVERLAY -> "Overlay"
    MapTool.ROAD -> "Road"
    MapTool.TRAP -> "Traps"
  }

internal fun MapTool.mapIcon(): ImageVector =
  when (this) {
    MapTool.SELECT -> Icons.Outlined.NearMe
    MapTool.TERRAIN -> Icons.Outlined.Terrain
    MapTool.OVERLAY -> Icons.Outlined.Layers
    MapTool.ROAD -> Icons.Outlined.Route
    MapTool.TRAP -> Icons.Outlined.WarningAmber
  }
