package com.lis.clash.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lis.clash.editor.*
import com.lis.clash.mapColumn
import com.lis.clash.mapRow
import com.lis.clash.toIndex
import kotlin.math.max
import kotlin.math.pow

val playerColors =
  listOf(
    Color(0xFFEF876B),
    Color(0xFF70B5E8),
    Color(0xFFE5BF61),
    Color(0xFFB99ADB),
    Color(0xFF83C599),
  )

fun terrainColor(id: Int): Color =
  when {
    id == 65535 -> Color(0xFF242C30)
    id == 0 -> Color(0xFF668B6B)
    id == 4 -> Color(0xFFEACD86)
    id == 707 -> Color(0xFF52715A)
    id == 711 -> Color(0xFFBB9260)
    id == 752 -> Color(0xFF8BAB68)
    id == 755 -> Color(0xFFD6A444)
    id in 1..3 || id in 751..753 -> Color(0xFF719269)
    id in 5..6 || id in 754..756 -> Color(0xFFDDC27F)
    id == 7 -> Color(0xFF485D50)
    id in 8..19 || id in 59..66 -> Color(0xFFB8B379)
    id in 20..31 -> Color(0xFF607B61)
    id in 45..57 -> Color(0xFF274F35)
    id in 58..96 -> Color(0xFF437048)
    id in 161..185 -> Color(0xFFA8A173)
    id in 186..219 || id in 746..749 -> Color(0xFF696964)
    id in 595..635 -> Color(0xFF397599)
    id in 707..714 -> Color(0xFFB3986A)
    else -> {
      val shades =
        listOf(
          0xFF789475,
          0xFF7A9B89,
          0xFF6B8995,
          0xFF9D9974,
          0xFF859C7F,
          0xFF8B806D,
          0xFF91AA86,
          0xFF657D74,
        )
      Color(shades[(id / 12).mod(shades.size)])
    }
  }

/** Simple symbols for the standard renderer and its palette. */
internal fun DrawScope.drawGroundDetail(id: Int, left: Float, top: Float, cell: Float) {
  val outline = Color(0xff26342e)
  when (id) {
    707,
    711 -> {
      val origin = Offset(left + cell * .2f, top + cell * .26f)
      val extent = Size(cell * .60f, cell * .46f)
      drawRect(Color(0xffd6cbb0), origin, extent)
      drawRect(outline, origin, extent, style = Stroke(cell * .055f))
      drawLine(
        outline,
        origin + Offset(0f, cell * .23f),
        origin + Offset(extent.width, cell * .23f),
        cell * .045f,
      )
      for (i in 0..1) {
        val joint = origin + Offset(cell * (.21f + .18f * i), cell * .23f * i)
        drawLine(outline, joint, joint + Offset(0f, cell * .23f), cell * .04f)
      }
    }
    752,
    755 -> {
      val center = Offset(left + cell * .5f, top + cell * .5f)
      drawCircle(outline, cell * .31f, center)
      drawCircle(Color(0xffffd66b), cell * .24f, center)
      drawCircle(Color(0xffb66b23), cell * .14f, center, style = Stroke(cell * .05f))
    }
  }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun WorldMap(state: EditorState) {
  val snapshot = state.snapshot
  val art = LocalArtwork.current
  val camera = state.camera
  var viewport by camera.view
  var canvasSize by camera.size
  var hovered by remember(state.document) { mutableStateOf<Int?>(null) }
  var autoFit by camera.fit
  val currentViewport by rememberUpdatedState(viewport)
  val rows = snapshot.mapHeight.coerceIn(1, 100)
  val columns = snapshot.mapWidth.coerceIn(1, 100)
  LaunchedEffect(state.document, canvasSize, autoFit, rows, columns) {
    if (autoFit && canvasSize.width > 0 && canvasSize.height > 0) {
      viewport =
        MapViewport.fit(canvasSize.width.toFloat(), canvasSize.height.toFloat(), rows, columns)
    }
  }
  val selected = state.selection
  val parentSelection =
    when (selected?.kind) {
      RecordKind.ARMY_UNIT -> RecordId(RecordKind.ARMY, selected.slot)
      RecordKind.BUILDING_UNIT -> RecordId(RecordKind.BUILDING, selected.slot)
      else -> selected
    }
  val selectedEntity = snapshot.entities.find { it.id == parentSelection }
  val selectedSlot =
    if (selected?.kind == RecordKind.TILE) selected.slot
    else selectedEntity?.let { toIndex(it.row, it.column) }
  LaunchedEffect(art != null) { if (art == null) camera.nativeInitialized = false }
  LaunchedEffect(state.document, art != null, canvasSize) {
    if (art != null && !camera.nativeInitialized && canvasSize.width > 0 && canvasSize.height > 0) {
      camera.nativeInitialized = true
      if (autoFit && state.mapFocusSequence == 0) state.nativeView()
    }
  }
  LaunchedEffect(state.mapFocusSequence, canvasSize) {
    if (
      state.mapFocusSequence > camera.focusedSequence &&
        canvasSize.width > 0 &&
        canvasSize.height > 0
    ) {
      val target = state.mapFocusRequest
      val parent =
        when (target?.kind) {
          RecordKind.ARMY_UNIT -> RecordId(RecordKind.ARMY, target.slot)
          RecordKind.BUILDING_UNIT -> RecordId(RecordKind.BUILDING, target.slot)
          else -> target
        }
      val entity = snapshot.entities.find { it.id == parent }
      val slot =
        if (target?.kind == RecordKind.TILE) target.slot
        else entity?.let { toIndex(it.row, it.column) }
      if (slot != null) {
        val cell = max(viewport.cellSize, 12f)
        val extent = if (entity?.id?.kind == RecordKind.BUILDING && entity.type in 1..2) 2f else 1f
        autoFit = false
        viewport =
          MapViewport(
            cell,
            canvasSize.width / 2f - (mapColumn(slot) + extent / 2) * cell,
            canvasSize.height / 2f - (mapRow(slot) + extent / 2) * cell,
          )
      }
      camera.focusedSequence = state.mapFocusSequence
    }
  }
  val document = state.document
  val painting = state.tool != MapTool.SELECT
  val grid =
    remember(
      document,
      snapshot.revision,
      state.tool,
      state.brushMode,
      state.brushSize,
      state.brushShape,
    ) {
      BrushGrid(snapshot, state.tool, state.brushMode, state.brushSize, state.brushShape)
    }
  var strokeSlots by remember(grid, state.busy) { mutableStateOf(setOf<Int>()) }
  val preview =
    remember(grid, hovered, strokeSlots, state.busy) {
      if (!painting || state.busy) emptySet()
      else if (strokeSlots.isNotEmpty()) strokeSlots else hovered?.let { grid.cells(it) }.orEmpty()
    }
  val brush = mapBrushes.find { it.tool == state.tool && it.value == state.paintValue }
  val activeLayers =
    listOf(
        state.showTerrain,
        state.showOverlays,
        state.showRoads,
        state.showArmies,
        state.showBuildings,
        state.showOccupancy,
        state.showTraps,
      )
      .count { it }

  fun paint(slots: List<Int>) {
    if (slots.isEmpty() || state.busy) return
    if (grid.mode == BrushMode.SAMPLE) {
      val value = state.tool.valueAt(snapshot.tiles[slots.first()])
      state.paintValue = value.toString()
      state.brushMode = BrushMode.DRAW
      state.notice = "Sampled ${state.tool.shortLabel()} · $value"
      return
    }
    val value = state.paintValue.toIntOrNull()
    if (value == null) {
      state.error = "Enter a whole number for the brush value."
      return
    }
    when (state.tool) {
      MapTool.TERRAIN ->
        state.execute(
          EditCommand.PaintTiles(slots, terrain = value),
          "Painted ${slots.size} terrain tile(s)",
        )
      MapTool.OVERLAY ->
        state.execute(
          EditCommand.PaintTiles(slots, overlay = value),
          "Painted ${slots.size} overlay tile(s)",
        )
      MapTool.ROAD ->
        state.execute(
          EditCommand.PaintTiles(slots, road = value),
          "Painted ${slots.size} road tile(s)",
        )
      MapTool.TRAP ->
        state.execute(EditCommand.SetTraps(slots, value), "Updated ${slots.size} trap tile(s)")
      else -> Unit
    }
  }
  val paintAction by rememberUpdatedState<(List<Int>) -> Unit>({ paint(it) })
  val canvasFocus = remember { FocusRequester() }
  LaunchedEffect(state.findOpen) {
    if (!state.findOpen && state.findSequence > 0) canvasFocus.requestFocus()
  }
  val intent = remember { MapPointerIntent() }
  val visible =
    remember(snapshot, state.ownerFilter, state.showArmies, state.showBuildings) {
      state.visibleFormations()
    }
  val input = remember(grid, state.busy, state.gesture, visible) { Any() }
  val stamp = state.stamp
  val selectedIds = state.selectedIds
  val selectedOnMap = visible.filter { it.id in selectedIds }
  var drag by remember(input) { mutableStateOf<FormationDrag?>(null) }
  var draggingArea by remember(input) { mutableStateOf<MapRegion?>(null) }
  var target by remember(input) { mutableStateOf<Int?>(null) }
  val placementSlot = if (drag != null) target else hovered
  val part = state.clipboard?.takeIf { state.pasting && !state.busy }
  val pasteCheck = checkPaste(document, snapshot.revision, part, placementSlot)
  val problem =
    pasteCheck?.problem
      ?: remember(input, placementSlot, drag, stamp) {
        when {
          state.busy -> null
          drag != null ->
            if (placementSlot == null) "Outside the map"
            else document.placementProblem(drag!!.at(placementSlot))
          stamp != null && placementSlot != null ->
            document.creationProblem(stamp.command(placementSlot))
          else -> null
        }
      }
  fun hit(slot: Int) = visible.lastOrNull { MapRegion(slot, slot).intersects(it) }
  val selectionAction by
    rememberUpdatedState<(Int) -> Unit>({ slot ->
      when {
        state.busy || intent.pan || intent.cancel -> Unit
        part != null -> state.pasteAt(slot)
        stamp != null -> state.place(stamp, slot)
        painting -> {
          state.selection = RecordId(RecordKind.TILE, slot)
          paintAction(grid.cells(slot).toList())
        }
        else -> {
          val id = hit(slot)?.id
          if (intent.add && id != null) {
            val ids = state.groupOnMap().map { it.id }.toSet()
            state.selectGroup(if (intent.toggle && id in ids) ids - id else ids + id)
          } else state.select(id ?: RecordId(RecordKind.TILE, slot))
        }
      }
    })
  Column(Modifier.fillMaxSize()) {
    Box(
      Modifier.weight(1f)
        .fillMaxWidth()
        .background(if (art == null) Color(0xFF243333) else Color(0xFF160F08))
        .mapFrame(art)
        .clipToBounds(),
    ) {
      if (state.showRulers) MapRulers(viewport, rows, columns, hovered)
      Box(
        Modifier.fillMaxSize()
          .then(if (state.showRulers) Modifier.padding(start = 23.dp, top = 19.dp) else Modifier)
          .clipToBounds(),
      ) {
        Canvas(
          Modifier.fillMaxSize()
            .focusRequester(canvasFocus)
            .onKeyEvent { state.mapKey(it) }
            .focusable()
            .onPointerEvent(PointerEventType.Press, pass = PointerEventPass.Initial) { event ->
              canvasFocus.requestFocus()
              intent.cancel = event.buttons.isSecondaryPressed
              intent.pan = event.buttons.isTertiaryPressed || event.keyboardModifiers.isAltPressed
              intent.toggle = event.keyboardModifiers.isCtrlPressed
              intent.add = intent.toggle || event.keyboardModifiers.isShiftPressed
              if (intent.cancel) {
                state.cancelMapTool()
                event.changes.forEach { it.consume() }
              }
            }
            .semantics {
              contentDescription =
                if (state.language == UiLanguage.POLISH)
                  "Mapa świata, $columns kolumn i $rows wierszy. Kliknij pole lub obiekt, aby go wybrać. Przeciągnij, aby przesunąć widok, lub użyj kółka myszy, aby zmienić powiększenie."
                else
                  "World map, $columns columns and $rows rows. Click to select a tile or entity. Drag to pan and scroll to zoom."
            }
            .onSizeChanged { size ->
              val previousSize = canvasSize
              canvasSize = size
              if (size.width > 0 && size.height > 0) {
                if (autoFit)
                  viewport =
                    MapViewport.fit(size.width.toFloat(), size.height.toFloat(), rows, columns)
                else if (previousSize.width > 0 && previousSize.height > 0) {
                  // Keep the same world point in view when a panel changes the canvas bounds.
                  viewport =
                    viewport.pan(
                      (size.width - previousSize.width) / 2f,
                      (size.height - previousSize.height) / 2f,
                    )
                }
              }
            }
            .onPointerEvent(PointerEventType.Enter) { event ->
              event.changes.firstOrNull()?.position?.let {
                hovered = viewport.tileAt(it.x, it.y, rows, columns)
              }
            }
            .onPointerEvent(PointerEventType.Move) { event ->
              event.changes.firstOrNull()?.position?.let {
                hovered = viewport.tileAt(it.x, it.y, rows, columns)
              }
            }
            .onPointerEvent(PointerEventType.Exit) { hovered = null }
            .onPointerEvent(PointerEventType.Scroll) { event ->
              event.changes.firstOrNull()?.let { change ->
                autoFit = false
                viewport =
                  viewport.zoom(
                    1.15f.pow(-change.scrollDelta.y),
                    change.position.x,
                    change.position.y,
                  )
              }
            }
            .pointerInput(input) {
              detectTapGestures { position ->
                currentViewport.tileAt(position.x, position.y, rows, columns)?.let {
                  selectionAction(it)
                }
              }
            }
            .pointerInput(input) {
              if (state.busy) return@pointerInput
              var anchor: Int? = null
              fun slotAt(point: Offset): Int? =
                if (point.x >= 0f && point.y >= 0f && point.x < size.width && point.y < size.height)
                  currentViewport.tileAt(point.x, point.y, rows, columns)
                else null
              fun clearGesture() {
                drag = null
                draggingArea = null
                target = null
                strokeSlots = emptySet()
              }
              fun extend(start: Offset, end: Offset) {
                val segment = currentViewport.tilesAlong(start, end, rows, columns)
                if (grid.mode == BrushMode.DRAW) {
                  strokeSlots = strokeSlots + grid.expand(segment)
                } else {
                  val first = anchor ?: segment.firstOrNull()?.also { anchor = it } ?: return
                  val last = segment.lastOrNull() ?: return
                  if (grid.mode == BrushMode.RECTANGLE || strokeSlots.isEmpty())
                    strokeSlots = grid.cells(first, last)
                }
              }
              detectDragGestures(
                orientationLock = null,
                onDragStart = { down, trigger, _ ->
                  anchor = null
                  val first = slotAt(down.position)
                  if (!intent.pan && !intent.cancel) {
                    when {
                      painting -> extend(down.position, trigger.position)
                      first == null || stamp != null || part != null -> Unit
                      state.marquee || intent.add ->
                        draggingArea = MapRegion(first, slotAt(trigger.position) ?: first)
                      else ->
                        hit(first)?.let { picked ->
                          val group = state.groupOnMap()
                          drag =
                            FormationDrag(first, if (picked in group) group else listOf(picked))
                          target = slotAt(trigger.position)
                        }
                    }
                  }
                },
                onDragCancel = { clearGesture() },
                onDragEnd = { release ->
                  val end = slotAt(release.position)
                  val moving = drag
                  val marquee = draggingArea
                  when {
                    intent.pan || intent.cancel || state.busy -> Unit
                    moving != null -> state.drop(moving, end)
                    marquee != null && end != null -> {
                      val area = marquee.copy(last = end)
                      val previous =
                        if (intent.add) state.groupOnMap().map { it.id }.toSet() else emptySet()
                      val ids = previous + visible.filter(area::intersects).map { it.id }
                      state.selectGroup(ids, area)
                      state.tool = MapTool.SELECT
                      state.notice =
                        "${area.columns} × ${area.rows} tiles · ${ids.size} formations selected"
                    }
                    painting -> {
                      extend(release.previousPosition, release.position)
                      paintAction(strokeSlots.toList())
                    }
                  }
                  clearGesture()
                },
                onDrag = { change, delta ->
                  change.consume()
                  val point = slotAt(change.position)
                  when {
                    intent.cancel -> Unit
                    intent.pan -> camera.move(camera.view.value.pan(delta.x, delta.y))
                    drag != null -> target = point
                    draggingArea != null ->
                      if (point != null) draggingArea = draggingArea?.copy(last = point)
                    painting -> extend(change.previousPosition, change.position)
                    else -> camera.move(camera.view.value.pan(delta.x, delta.y))
                  }
                },
              )
            },
        ) {
          val cell = viewport.cellSize
          val ox = viewport.x
          val oy = viewport.y
          snapshot.tiles.forEach { original ->
            if (original.row >= rows || original.column >= columns) return@forEach
            val left = ox + original.column * cell
            val top = oy + original.row * cell
            if (left + cell < 0 || top + cell < 0 || left > size.width || top > size.height)
              return@forEach
            val tile =
              if (part != null && placementSlot != null) part.previewTile(original, placementSlot)
              else if (brush != null && grid.mode != BrushMode.SAMPLE && original.slot in preview) {
                val value = brush.value.toInt()
                when (brush.tool) {
                  MapTool.TERRAIN -> original.copy(terrain = value)
                  MapTool.OVERLAY -> original.copy(overlay = value)
                  MapTool.ROAD -> original.copy(road = value)
                  else -> original
                }
              } else original
            val ground = if (state.showTerrain) art?.tiles?.get(tile.terrain) else null
            if (ground != null) sprite(ground, left, top, cell)
            else
              drawRect(
                if (state.showTerrain) terrainColor(tile.terrain) else Color(0xFF2B393B),
                Offset(left, top),
                Size(cell + .4f, cell + .4f),
              )
            if (ground == null && state.showTerrain && cell >= 8f) {
              val variation = (tile.row * 31 + tile.column * 17).mod(7)
              if (variation < 3)
                drawRect(
                  Color.White.copy(alpha = .018f * (variation + 1)),
                  Offset(left, top),
                  Size(cell, cell),
                )
              if (cell >= 12f && tile.terrain >= 707)
                drawGroundDetail(tile.terrain, left, top, cell)
              if (tile.terrain in 603..610 && cell >= 12f) {
                drawLine(
                  Color(0xFFCEE1DD).copy(alpha = .28f),
                  Offset(left + cell * .2f, top + cell * .55f),
                  Offset(left + cell * .7f, top + cell * .55f),
                  max(1f, cell * .035f),
                )
              } else if (
                (tile.terrain == 0 || tile.terrain == 4) && cell >= 16f && variation == 0
              ) {
                drawLine(
                  Color(0xFF254839).copy(alpha = .2f),
                  Offset(left + cell * .62f, top + cell * .55f),
                  Offset(left + cell * .69f, top + cell * .37f),
                  max(1f, cell * .04f),
                )
              }
            }
            if (state.showOverlays && tile.overlay != 65535) {
              val overlay = art?.tiles?.get(tile.overlay)
              if (overlay != null) sprite(overlay, left, top, cell)
              else
                drawCircle(
                  Color(0xFF354C3B).copy(alpha = .55f),
                  cell * .25f,
                  Offset(left + cell * .55f, top + cell * .5f),
                )
            }
            if (state.showRoads && tile.road != 65535) {
              val road = art?.tiles?.get(tile.road)
              if (road != null) sprite(road, left, top, cell)
              else drawRoad(tile.road, left, top, cell)
            }
            if (state.showTraps && tile.trapMask != 0) {
              drawLine(
                Color(0xFFFFA97D),
                Offset(left + cell * .3f, top + cell * .3f),
                Offset(left + cell * .7f, top + cell * .7f),
                max(1f, cell * .1f),
              )
              drawLine(
                Color(0xFFFFA97D),
                Offset(left + cell * .7f, top + cell * .3f),
                Offset(left + cell * .3f, top + cell * .7f),
                max(1f, cell * .1f),
              )
            }
            if (state.placementLayer && original.placementBlock() != null) {
              val color = if (original.occupancy != 65535) Color(0xFFFFB440) else Color(0xFFE83729)
              drawRect(color.copy(alpha = .52f), Offset(left, top), Size(cell, cell))
              if (cell >= 10) {
                drawLine(
                  color,
                  Offset(left + cell * .1f, top + cell * .9f),
                  Offset(left + cell * .9f, top + cell * .1f),
                  max(1.5f, cell * .06f),
                )
              }
            }
            if (state.showOccupancy && tile.occupancy != 65535) {
              val occupancyColor =
                if (tile.occupancy in 0..499) Color(0xFF77D1E9)
                else if (tile.occupancy in 0x8000..0x8063) Color(0xFFEDD27D) else Color(0xFFFF6C7D)
              drawRect(occupancyColor.copy(alpha = .42f), Offset(left, top), Size(cell, cell))
              drawRect(
                occupancyColor,
                Offset(left + .5f, top + .5f),
                Size(cell - 1, cell - 1),
                style = Stroke(1f),
              )
            }
            if (state.showGrid && cell >= 7f) {
              drawRect(
                Color(0xFF21352C).copy(alpha = .17f),
                Offset(left, top),
                Size(cell, cell),
                style = Stroke(1f),
              )
              if (tile.column % 10 == 0)
                drawLine(
                  Color(0xFF21352C).copy(alpha = .32f),
                  Offset(left, top),
                  Offset(left, top + cell),
                  1f,
                )
              if (tile.row % 10 == 0)
                drawLine(
                  Color(0xFF21352C).copy(alpha = .32f),
                  Offset(left, top),
                  Offset(left + cell, top),
                  1f,
                )
            }
            if (tile.slot in preview) {
              drawRect(
                (brush?.color ?: Color.White).copy(
                  alpha = if (art != null || brush?.tool == MapTool.ROAD) .18f else .45f,
                ),
                Offset(left, top),
                Size(cell, cell),
              )
              drawRect(
                Color.White.copy(alpha = .35f),
                Offset(left, top),
                Size(cell, cell),
                style = Stroke(1f),
              )
            }
          }
          if (state.showEntities)
            snapshot.entities
              .filter { state.ownerFilter == null || it.owner == state.ownerFilter }
              .forEach { entity ->
                if (
                  entity.id.kind == RecordKind.ARMY && !state.showArmies ||
                    entity.id.kind == RecordKind.BUILDING && !state.showBuildings
                )
                  return@forEach
                val left = ox + entity.column * cell
                val top = oy + entity.row * cell
                if (
                  left + 2 * cell < 0 ||
                    top + 2 * cell < 0 ||
                    left > size.width ||
                    top > size.height
                )
                  return@forEach
                if (art != null && cell >= 16f && drawClashEntity(art, entity, left, top, cell))
                  return@forEach
                val color = playerColors.getOrElse(entity.owner) { Color.LightGray }
                if (entity.id.kind == RecordKind.BUILDING) {
                  val extent = cell * if (entity.type in 1..2) 2 else 1
                  drawRect(Color(0xFF182A2D), Offset(left, top), Size(extent, extent))
                  drawRect(
                    color,
                    Offset(left + 1.5f, top + 1.5f),
                    Size(max(1f, extent - 3f), max(1f, extent - 3f)),
                    style = Stroke(max(2f, cell * .18f)),
                  )
                  if (cell > 6f)
                    drawRect(
                      color,
                      Offset(left + extent * .35f, top + extent * .35f),
                      Size(extent * .3f, extent * .3f),
                    )
                } else {
                  val center = Offset(left + cell / 2, top + cell / 2)
                  val radius = max(cell * .48f, 3.5f)
                  val path =
                    Path().apply {
                      moveTo(center.x, center.y - radius)
                      lineTo(center.x + radius, center.y)
                      lineTo(center.x, center.y + radius)
                      lineTo(center.x - radius, center.y)
                      close()
                    }
                  drawPath(path, color)
                  drawPath(path, Color(0xFF182A2D), style = Stroke(1.5f))
                }
              }
          fun frame(
            row: Int,
            column: Int,
            width: Int,
            height: Int,
            color: Color,
            fill: Boolean = false,
          ) {
            val pos = Offset(ox + column * cell, oy + row * cell)
            val extent = Size(width * cell, height * cell)
            if (fill) drawRect(color.copy(alpha = .24f), pos, extent)
            drawRect(Color.Black.copy(alpha = .6f), pos, extent, style = Stroke(4f))
            drawRect(color, pos, extent, style = Stroke(2.4f))
          }
          (draggingArea ?: state.region)?.let { area ->
            frame(area.top, area.left, area.columns, area.rows, Color(0xFF8FDEFF), true)
          }
          val selectedColor = Color(0xFFFFDB87)
          if (selected?.kind == RecordKind.TILE && state.region == null)
            selectedSlot?.let { frame(mapRow(it), mapColumn(it), 1, 1, selectedColor) }
          val outlined =
            if (selectedOnMap.isNotEmpty()) selectedOnMap
            else
              listOfNotNull(selectedEntity?.takeIf { it in visible && selected?.unitSlot != null })
          for (entity in outlined) frame(
            entity.row,
            entity.column,
            entity.extent,
            entity.extent,
            selectedColor,
          )
          val placementColor =
            when {
              problem != null -> Color(0xFFFF6056)
              part != null && pasteCheck == null -> Color(0xFFFFD27B)
              else -> Color(0xFF82FA98)
            }
          if (!state.busy && placementSlot != null) {
            if (part != null) {
              val row = mapRow(placementSlot)
              val col = mapColumn(placementSlot)
              for (entity in part.entities) {
                val y = row + entity.row
                val x = col + entity.column
                if (art != null && cell >= 16f)
                  drawClashEntity(art, entity, ox + x * cell, oy + y * cell, cell)
                else
                  drawRect(
                    playerColors.getOrElse(entity.owner) { placementColor },
                    Offset(ox + x * cell, oy + y * cell),
                    Size(entity.extent * cell, entity.extent * cell),
                  )
                frame(y, x, entity.extent, entity.extent, placementColor)
              }
              frame(row, col, part.columns, part.rows, placementColor, true)
            }
            drag?.let { moving ->
              moving.at(placementSlot).forEachIndexed { i, move ->
                val entity = moving.entities[i]
                if (art != null && cell >= 16f)
                  drawClashEntity(art, entity, ox + move.column * cell, oy + move.row * cell, cell)
                frame(move.row, move.column, entity.extent, entity.extent, placementColor, true)
              }
            }
            stamp?.let {
              val row = mapRow(placementSlot)
              val col = mapColumn(placementSlot)
              if (art != null && cell >= 16f)
                drawStamp(art, it, ox + col * cell, oy + row * cell, cell)
              frame(row, col, it.extent, it.extent, placementColor, true)
            }
          }
          hovered?.let { slot ->
            val origin = Offset(ox + mapColumn(slot) * cell, oy + mapRow(slot) * cell)
            drawRect(
              Color.White.copy(alpha = .8f),
              origin,
              Size(cell, cell),
              style = Stroke(if (painting) 2f else 1f),
            )
          }
        }
      }
      if (!painting && snapshot.players.none { it.active })
        Surface(
          Modifier.align(Alignment.TopCenter).padding(18.dp).widthIn(max = 370.dp),
          color = MaterialTheme.colorScheme.surface.copy(alpha = .97f),
          shape = RoundedCornerShape(12.dp),
          shadowElevation = 6.dp,
        ) {
          Column(Modifier.padding(18.dp)) {
            Text(tr("Start with your players"), style = MaterialTheme.typography.titleMedium)
            Text(
              tr("Enable a human player, then place a starting army or castle in this world."),
              Modifier.padding(top = 7.dp, bottom = 12.dp),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = { state.page = WorkspacePage.PLAYERS }) {
              Text(tr("Configure players"))
            }
          }
        }
    }
    Row(
      Modifier.fillMaxWidth().height(25.dp).padding(horizontal = 9.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        tr("World canvas"),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
      )
      val position = placementSlot?.let { "${mapRow(it)},${mapColumn(it)}" }
      Text(
        if (problem != null) tr(problem)
        else if (part != null && state.language == UiLanguage.POLISH)
          "Wklej ${part.columns} × ${part.rows} · Obiekty ${part.entities.size} · Esc kończy"
        else if (part != null)
          "Paste ${part.columns} × ${part.rows} · ${part.entities.size} formations · Esc to finish"
        else if (drag != null && position != null)
          "${tr("Move")} ${drag!!.entities.size} · $position"
        else if (draggingArea != null)
          "${draggingArea!!.columns} × ${draggingArea!!.rows} ${tr("tiles")}"
        else if (stamp != null)
          "${tr("Place")} ${stamp.label(state.language)} · ${playerName(state,stamp.owner)} · ${tr("Esc to finish")}"
        else if (state.marquee) tr("Drag a rectangle to select · Esc to finish")
        else if (painting)
          "${tr(grid.mode.label)}  ·  ${state.language.tileCount(preview.size)}" +
            (position?.let { "  ·  $it" } ?: "")
        else if (state.placementLayer && hovered == null)
          tr("Amber · Occupied    Red · Blocked ground")
        else
          hovered?.let {
            "${state.language.text("Row")} ${mapRow(it)}  ·  ${state.language.text("Col")} ${mapColumn(it)}  ·  #$it"
          } ?: tr("Drag to move or pan  ·  Ctrl / Shift to select  ·  Scroll to zoom"),
        modifier = Modifier.weight(1f),
        style = MaterialTheme.typography.labelSmall,
        color =
          if (problem != null) MaterialTheme.colorScheme.error
          else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      val hoveredTile = hovered?.let { slot ->
        snapshot.tiles.getOrNull(slot)?.takeIf { it.slot == slot }
      }
      Text(
        if (painting && hoveredTile != null)
          "${tr(state.tool.shortLabel())} ${state.tool.valueAt(hoveredTile)}"
        else if (state.placementLayer)
          tr(hoveredTile?.let { it.placementBlock() ?: "Clear ground" } ?: "Placement limits")
        else if (hoveredTile != null) "${tr("Terrain")} ${hoveredTile.terrain}"
        else if (state.language == UiLanguage.POLISH) "Warstwy · $activeLayers z 7"
        else "$activeLayers of 7 layers",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
