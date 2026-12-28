package com.lis.clash.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lis.clash.editor.*

internal data class MapBrush(
  val label: String,
  val tool: MapTool,
  val value: String,
  val color: Color,
)

internal val mapBrushes = buildList {
  val terrain =
    mapOf(
      0 to "Grassland",
      4 to "Sand",
      707 to "Grass foundation",
      711 to "Sand foundation",
      752 to "Grass treasure",
      755 to "Sand treasure",
    )
  for (id in TileEditingPolicy.terrainIds) add(
    MapBrush(
      terrain.getValue(id),
      MapTool.TERRAIN,
      id.toString(),
      terrainColor(id),
    ),
  )
  val roads =
    listOf(
      "Vertical road",
      "Horizontal road",
      "South & east",
      "West, south & east",
      "West & south",
      "North, south & east",
      "Crossroads",
      "North, south & west",
      "North & east",
      "West, north & east",
      "West & north",
      "Track south",
      "Track north",
      "Track west",
      "Track east",
    )
  for ((i, id) in TileEditingPolicy.roadIds.filter { it != 65535 }.sorted().withIndex()) add(
    MapBrush(roads[i], MapTool.ROAD, id.toString(), Color(0xFFD8C698)),
  )
  for (id in TileEditingPolicy.overlayIds.filter { it != 65535 }) add(
    MapBrush("Religious site $id", MapTool.OVERLAY, id.toString(), Color(0xFF9DADC0)),
  )
  add(MapBrush("Clear overlay", MapTool.OVERLAY, "65535", Color(0xFFBAC6BF)))
  add(MapBrush("Clear road", MapTool.ROAD, "65535", Color(0xFFBAC6BF)))
}

@Composable
internal fun MapDock(state: EditorState, modifier: Modifier, action: (String, RecordId) -> Unit) {
  Column(
    modifier
      .background(MaterialTheme.colorScheme.surface)
      .artTexture(LocalArtwork.current, opacity = .08f),
  ) {
    if (state.singleDock && state.showMinimap) SingleDockOverview(state)
    Row(Modifier.fillMaxWidth().height(38.dp), verticalAlignment = Alignment.CenterVertically) {
      for (panel in MapPanel.entries) {
        val active = state.mapPanel == panel
        Column(
          Modifier.weight(1f)
            .fillMaxHeight()
            .clickable { state.openPanel(panel) }
            .semantics { selected = active },
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Text(
              tr(
                when (panel) {
                  MapPanel.TOOLS -> "Palette"
                  MapPanel.INSPECTOR -> "Inspector"
                  MapPanel.HISTORY -> "History"
                },
              ),
              style = MaterialTheme.typography.labelLarge,
              color =
                if (active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          HorizontalDivider(
            thickness = 2.dp,
            color = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
          )
        }
      }
      StudioIconButton("Close inspector", Icons.Outlined.Close) { state.inspectorOpen = false }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    when (state.mapPanel) {
      MapPanel.INSPECTOR -> Inspector(state, Modifier.fillMaxSize(), action)
      MapPanel.TOOLS -> ToolPalette(state)
      MapPanel.HISTORY -> HistoryList(state)
    }
  }
}

@Composable
private fun HistoryList(state: EditorState) {
  val history =
    remember(state.document, state.snapshot.revision, state.snapshot.dirty) {
      state.document.history()
    }
  val current = history.indexOfFirst { it.current }
  val scroll = rememberLazyListState()
  LaunchedEffect(current) { if (current >= 0) scroll.scrollToItem((current - 2).coerceAtLeast(0)) }
  SectionLabel("EDIT HISTORY", Modifier.padding(12.dp))
  Text(
    tr("Choose a step to undo or restore changes."),
    Modifier.padding(horizontal = 12.dp),
    style = MaterialTheme.typography.bodySmall,
  )
  LazyColumn(Modifier.fillMaxWidth().padding(top = 10.dp), state = scroll) {
    items(history) { item ->
      Row(
        Modifier.fillMaxWidth()
          .background(
            if (item.current) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
          )
          .clickable(enabled = !state.busy && !item.current) { state.historyAt(item.index) }
          .semantics {
            selected = item.current
            contentDescription =
              if (state.language == UiLanguage.POLISH) "Krok historii ${item.index}"
              else "History step ${item.index}"
          }
          .padding(12.dp, 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          item.index.toString().padStart(2, '0'),
          Modifier.width(32.dp),
          style = MaterialTheme.typography.labelSmall,
        )
        Text(
          tr(item.label),
          Modifier.weight(1f),
          color =
            if (item.index > current) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.onSurface,
          style = MaterialTheme.typography.bodySmall,
          fontWeight = if (item.current) FontWeight.Bold else FontWeight.Normal,
        )
        if (item.saved) Icon(Icons.Outlined.Save, "Saved step", Modifier.size(16.dp))
        if (item.current) Icon(Icons.Outlined.Check, "Current step", Modifier.size(16.dp))
      }
    }
  }
}

@Composable
private fun SingleDockOverview(state: EditorState) {
  val camera = state.camera
  Row(
    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(5.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Minimap(state, camera.view.value, camera.size.value, Modifier.weight(1.13f), camera::move)
    Column(Modifier.weight(1f).padding(start = 5.dp)) {
      Text(
        "${state.snapshot.mapWidth} × ${state.snapshot.mapHeight}",
        Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
      )
      for (page in WorkspacePage.entries.filter { it != WorkspacePage.MAP }) {
        Row(
          Modifier.fillMaxWidth()
            .height(34.dp)
            .clickable {
              state.page = page
              if (page == WorkspacePage.SCENARIO) state.selection = null
            }
            .padding(horizontal = 5.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(page.icon(), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
          Text(
            tr(page.label),
            Modifier.padding(start = 5.dp),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
  HorizontalDivider()
}

@Composable
private fun ToolPalette(state: EditorState) {
  Column(Modifier.fillMaxSize()) {
    Row(
      Modifier.fillMaxWidth().padding(10.dp, 6.dp),
      horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      for (objects in listOf(false, true)) {
        val on = state.paletteObjects == objects
        Row(
          Modifier.weight(1f)
            .height(30.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(
              if (on) MaterialTheme.colorScheme.primaryContainer
              else MaterialTheme.colorScheme.surfaceContainerHigh,
            )
            .clickable(enabled = !state.busy) {
              if (!on) state.tool = MapTool.SELECT
              state.paletteObjects = objects
            }
            .semantics { selected = on },
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.Center,
        ) {
          Icon(
            if (objects) Icons.Outlined.Fort else Icons.Outlined.Terrain,
            null,
            Modifier.size(16.dp),
          )
          Text(
            tr(if (objects) "Objects" else "Tiles"),
            Modifier.padding(start = 5.dp),
            style = MaterialTheme.typography.labelLarge,
          )
        }
      }
    }
    if (state.paletteObjects) ObjectPalette(state) else TilePalette(state)
  }
}

@Composable
private fun TilePalette(state: EditorState) {
  val active = mapBrushes.find { it.tool == state.tool && it.value == state.paintValue }
  val enabled = state.tool != MapTool.SELECT
  val scroll = rememberScrollState()
  Column(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
    Row(Modifier.fillMaxWidth().height(38.dp), verticalAlignment = Alignment.CenterVertically) {
      Icon(
        if (enabled) state.tool.mapIcon() else Icons.Outlined.Brush,
        null,
        Modifier.size(17.dp),
        tint = MaterialTheme.colorScheme.primary,
      )
      Text(
        tr(if (enabled) active?.label ?: state.tool.shortLabel() else "Choose a brush"),
        Modifier.weight(1f).padding(start = 7.dp),
        style = MaterialTheme.typography.titleSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (enabled)
        StudioIconButton("Stop painting", Icons.Outlined.NearMe) { state.tool = MapTool.SELECT }
    }
    if (enabled) BrushValue(state)
    else
      Text(
        tr("Select a tile below, then paint on the map."),
        Modifier.padding(bottom = 8.dp),
        style = MaterialTheme.typography.bodySmall,
      )
    Row(Modifier.fillMaxWidth().height(37.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
      BrushMode.entries.forEach { mode ->
        val on = state.brushMode == mode
        Box(
          Modifier.weight(1f)
            .height(32.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(
              if (on) MaterialTheme.colorScheme.primaryContainer
              else MaterialTheme.colorScheme.surfaceContainerHigh,
            )
            .clickable(enabled = !state.busy) {
              state.brushMode = mode
              if (!enabled) {
                state.tool = MapTool.TERRAIN
                state.paintValue = "0"
              }
            }
            .semantics { selected = on },
          contentAlignment = Alignment.Center,
        ) {
          Icon(mode.icon, tr(mode.label), Modifier.size(17.dp))
        }
      }
    }
    if (state.brushMode == BrushMode.DRAW) {
      Row(
        Modifier.fillMaxWidth().height(36.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        for (shape in BrushShape.entries) {
          val activeShape = state.brushShape == shape
          Box(
            Modifier.width(30.dp)
              .height(31.dp)
              .clip(RoundedCornerShape(3.dp))
              .background(
                if (activeShape) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh,
              )
              .clickable(enabled = !state.busy) { state.brushShape = shape }
              .semantics { selected = activeShape },
            contentAlignment = Alignment.Center,
          ) {
            Icon(shape.icon, tr(shape.label), Modifier.size(17.dp))
          }
        }
        VerticalDivider(modifier = Modifier.height(31.dp))
        for (size in listOf(1, 3, 5, 7, 9)) {
          val on = state.brushSize == size
          Row(
            Modifier.weight(1f)
              .height(31.dp)
              .clip(RoundedCornerShape(3.dp))
              .background(
                if (on) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh,
              )
              .clickable(enabled = !state.busy) { state.brushSize = size }
              .semantics {
                selected = on
                contentDescription =
                  if (state.language == UiLanguage.POLISH) "Rozmiar pędzla $size"
                  else "Brush size $size"
              },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
          ) {
            Box(
              Modifier.size((size + 3).dp)
                .background(
                  MaterialTheme.colorScheme.primary,
                  if (state.brushShape == BrushShape.ROUND)
                    androidx.compose.foundation.shape.CircleShape
                  else RectangleShape,
                ),
            )
            Text(
              size.toString(),
              Modifier.padding(start = 5.dp),
              style = MaterialTheme.typography.labelSmall,
            )
          }
        }
      }
    } else
      Text(
        tr(state.brushMode.label),
        Modifier.padding(vertical = 6.dp),
        style = MaterialTheme.typography.labelMedium,
      )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Box(Modifier.weight(1f)) {
      Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(end = 7.dp, bottom = 10.dp)) {
        for (tool in listOf(MapTool.TERRAIN, MapTool.ROAD, MapTool.OVERLAY)) {
          val items = mapBrushes.filter { it.tool == tool }
          Row(
            Modifier.height(32.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            SectionLabel(
              when (tool) {
                MapTool.TERRAIN -> "TERRAIN"
                MapTool.ROAD -> "ROADS & TRACKS"
                else -> "SITES & OVERLAYS"
              },
            )
            Spacer(Modifier.weight(1f))
            Text(
              items.size.toString(),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          val columns = if (tool == MapTool.OVERLAY) 5 else 6
          for (row in items.chunked(columns)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
              for (brush in row) {
                val image = LocalArtwork.current?.tiles?.get(brush.value.toInt())
                val checked = brush == active
                Box(
                  Modifier.weight(1f)
                    .padding(bottom = 3.dp)
                    .aspectRatio(1f)
                    .background(
                      if (image != null || brush.value == "65535") Color(0xFF393526)
                      else if (tool == MapTool.ROAD) Color(0xFF496749) else brush.color,
                    )
                    .clickable(enabled = !state.busy) {
                      state.tool = tool
                      state.paintValue = brush.value
                    }
                    .semantics {
                      selected = checked
                      contentDescription = "${state.language.text(brush.label)} · ${brush.value}"
                    }
                    .border(
                      if (checked) 3.dp else 1.dp,
                      if (checked) Color(0xffffcc5a) else MaterialTheme.colorScheme.outlineVariant,
                    ),
                  contentAlignment = Alignment.Center,
                ) {
                  if (image != null)
                    Image(image, null, Modifier.fillMaxSize(), filterQuality = FilterQuality.None)
                  else if (brush.value == "65535")
                    Icon(Icons.Outlined.RestartAlt, null, Modifier.size(22.dp), tint = Color.White)
                  else if (tool == MapTool.ROAD)
                    Canvas(Modifier.fillMaxSize()) {
                      drawRoad(brush.value.toInt(), 0f, 0f, size.minDimension)
                    }
                  else if (tool == MapTool.TERRAIN && brush.value.toInt() >= 707)
                    Canvas(Modifier.fillMaxSize()) {
                      drawGroundDetail(brush.value.toInt(), 0f, 0f, size.minDimension)
                    }
                  else Icon(tool.mapIcon(), null, Modifier.size(21.dp), tint = Color(0xff203634))
                  if (brush.value != "65535")
                    Text(
                      brush.value,
                      Modifier.align(Alignment.BottomEnd)
                        .background(Color.Black.copy(alpha = .68f))
                        .padding(horizontal = 3.dp),
                      style = MaterialTheme.typography.labelSmall,
                      color = Color.White,
                    )
                }
              }
              repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
          }
        }
        TextButton(
          {
            state.tool = MapTool.TRAP
            state.paintValue = state.defaultTrapBrushValue()
          },
          enabled = !state.busy,
        ) {
          Icon(Icons.Outlined.WarningAmber, null, Modifier.size(16.dp))
          Text(tr("Trap brush"), Modifier.padding(start = 7.dp))
        }
      }
      VerticalScrollbar(
        rememberScrollbarAdapter(scroll),
        Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(5.dp),
      )
    }
  }
}
