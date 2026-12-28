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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lis.clash.UnitTypes
import com.lis.clash.editor.*

private val commaSpace = Regex("""(?<=[0-9])\s*,\s*(?=[0-9])""")
private val mapPosition = Regex("[0-9]+,[0-9]+")
private val recordNumber = Regex("#[0-9]+")

/** Find across all placed formations, including objects outside the current player filter. */
internal fun EditorState.mapMatches(): List<EntitySnapshot> {
  val terms = mapSearch.trim().lowercase().replace(commaSpace, ",").split(Regex("\\s+"))
  val (positions, other) = terms.partition(mapPosition::matches)
  val (ids, words) = other.partition(recordNumber::matches)
  val cells = positions.map {
    it.substringBefore(',').toIntOrNull() to it.substringAfter(',').toIntOrNull()
  }
  val slots = ids.map { it.drop(1).toIntOrNull() }
  return snapshot.entities
    .filter { entity ->
      if (
        slots.any { it != entity.id.slot } ||
          cells.any { (row, col) -> row != entity.row || col != entity.column }
      )
        return@filter false
      if (words.isEmpty()) return@filter true
      val line = buildString {
        append(recordLabel(entity.id))
        append(" ${entity.name} ${entity.row},${entity.column} ")
        append(playerName(this@mapMatches, entity.owner))
        if (entity.id.kind == RecordKind.BUILDING) {
          append(" budynek ")
          append(
            listOf("Building Budynek", "Fortress Twierdza", "Castle Zamek")
              .getOrNull(entity.type)
              .orEmpty(),
          )
        } else append(" armia ")
        for (unit in entity.units) {
          append(' ')
          append(UnitTypes.metadata(unit.type)?.localizedNames.orEmpty())
        }
      }
        .lowercase()
      words.all { it in line }
    }
    .sortedWith(compareBy({ it.row }, { it.column }, { it.id.slot }))
}

internal fun EditorState.findNext(backward: Boolean = false) {
  if (busy || !hasDocument) return
  val matches = mapMatches()
  if (matches.isEmpty()) {
    notice = "No matching objects"
    return
  }
  val current = matches.indexOfFirst { it.id == selection }
  val next =
    if (current < 0 && backward) matches.lastIndex
    else (current + if (backward) -1 else 1).mod(matches.size)
  val item = matches[next]
  showOnMap(item.id)
  notice = "${recordLabel(item.id)} · ${next+1} / ${matches.size} · ${item.row},${item.column}"
}

internal fun EditorState.openFind() {
  page = WorkspacePage.MAP
  findOpen = true
  findSequence++
}

@Composable
internal fun MapFindBar(state: EditorState) {
  val matches = remember(state.snapshot, state.mapSearch) { state.mapMatches() }
  val focus = remember { FocusRequester() }
  val current = matches.indexOfFirst { it.id == state.selection }
  LaunchedEffect(state.findSequence) { focus.requestFocus() }
  Row(
    Modifier.fillMaxWidth()
      .background(MaterialTheme.colorScheme.surfaceContainerHigh)
      .padding(horizontal = 10.dp)
      .height(42.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(7.dp),
  ) {
    Icon(
      Icons.Outlined.Search,
      null,
      Modifier.size(18.dp),
      tint = MaterialTheme.colorScheme.primary,
    )
    BasicTextField(
      value = state.mapSearch,
      onValueChange = { state.mapSearch = it },
      singleLine = true,
      enabled = !state.busy,
      modifier =
        Modifier.weight(1f)
          .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(3.dp))
          .padding(8.dp)
          .focusRequester(focus)
          .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) false
            else
              when (event.key) {
                Key.Enter,
                Key.F3 -> {
                  state.findNext(event.isShiftPressed)
                  true
                }
                Key.Escape -> {
                  state.findOpen = false
                  true
                }
                else -> false
              }
          }
          .semantics { contentDescription = state.language.text("Find on map") },
      textStyle =
        MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
      cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
      decorationBox = { field ->
        Box {
          if (state.mapSearch.isEmpty())
            Text(
              tr("Name, unit, player or row,column"),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          field()
        }
      },
    )
    Text(
      if (matches.isEmpty()) tr("No matches")
      else if (current >= 0) "${current+1} / ${matches.size}"
      else if (state.language == UiLanguage.POLISH) "Wyniki · ${matches.size}"
      else if (matches.size == 1) "1 match" else "${matches.size} matches",
      style = MaterialTheme.typography.labelMedium,
    )
    StudioIconButton("Previous match", Icons.Outlined.KeyboardArrowUp, matches.isNotEmpty()) {
      state.findNext(true)
    }
    StudioIconButton("Next match", Icons.Outlined.KeyboardArrowDown, matches.isNotEmpty()) {
      state.findNext()
    }
    StudioIconButton("Close search", Icons.Outlined.Close) { state.findOpen = false }
  }
}

internal fun TileSnapshot.placementBlock(): String? =
  when {
    occupancy != 65535 -> "Occupied"
    trapMask != 0 -> "Trap"
    overlay != 65535 -> "Site"
    terrain !in TileEditingPolicy.placementGroundIds -> "Unsupported ground"
    else -> null
  }
