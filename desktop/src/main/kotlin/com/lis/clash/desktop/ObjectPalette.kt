package com.lis.clash.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lis.clash.UnitTypes
import com.lis.clash.editor.*

@Composable
internal fun ObjectPalette(state: EditorState) {
  val players = state.snapshot.players.filter { it.active }
  val owner =
    players.find { it.id.slot == state.placementPlayer }
      ?: players.find { it.id.slot == state.ownerFilter }
      ?: players.firstOrNull()
  if (owner == null) {
    Column(Modifier.padding(14.dp)) {
      Text(tr("Enable a player to place a formation."), style = MaterialTheme.typography.bodyMedium)
      TextButton({ state.page = WorkspacePage.PLAYERS }) { Text(tr("Player setup")) }
    }
    return
  }
  val art = LocalArtwork.current
  val selected = state.stamp
  val scroll = rememberScrollState()
  val slot = owner.id.slot
  Column(Modifier.padding(horizontal = 10.dp).fillMaxHeight()) {
    Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
      for (player in players) {
        val id = player.id.slot
        val flag = art?.flags?.get(id)
        val active = id == slot
        Box(
          Modifier.padding(end = 3.dp)
            .size(30.dp)
            .background(
              if (active) MaterialTheme.colorScheme.primaryContainer
              else MaterialTheme.colorScheme.surfaceContainerHigh,
            )
            .border(
              if (active) 2.dp else 1.dp,
              if (active) MaterialTheme.colorScheme.primary
              else MaterialTheme.colorScheme.outlineVariant,
            )
            .clickable(enabled = !state.busy) {
              state.placementPlayer = id
              if (selected != null) state.startStamp(selected.copy(owner = id))
            }
            .semantics {
              this.selected = active
              contentDescription =
                if (state.language == UiLanguage.POLISH) "Dodaj dla gracza $id · ${player.name}"
                else "Place for player $id · ${player.name}"
            },
          contentAlignment = Alignment.Center,
        ) {
          if (flag != null)
            Image(flag, null, Modifier.size(21.dp), filterQuality = FilterQuality.None)
          else Icon(Icons.Outlined.Flag, null, Modifier.size(20.dp), tint = playerColors[id])
        }
      }
      Spacer(Modifier.width(5.dp))
      PlayerDot(slot)
      Text(
        playerName(state, slot),
        Modifier.weight(1f).padding(start = 6.dp),
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (selected != null)
        StudioIconButton("Stop placing", Icons.Outlined.Close) { state.cancelMapTool() }
    }
    Text(
      if (selected == null) tr("Choose a building or a starting unit.")
      else
        "${selected.label(state.language)} · ${selected.extent} × ${selected.extent} · ${tr("Esc to finish")}",
      Modifier.padding(vertical = 6.dp),
      style = MaterialTheme.typography.bodySmall,
    )
    Box(Modifier.weight(1f)) {
      Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(end = 7.dp, bottom = 8.dp)) {
        for (army in listOf(false, true)) {
          val items = if (army) UnitTypes.all.map { it.id } else listOf(0, 1, 2)
          SectionLabel(
            if (army) "STARTING ARMIES" else "BUILDINGS",
            Modifier.padding(vertical = 10.dp),
          )
          val columns = if (army && art != null) 4 else 3
          for (row in items.chunked(columns)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              for (type in row) {
                val stamp = PlacementStamp(slot, army, type)
                val checked = stamp == selected
                Column(
                  Modifier.weight(1f)
                    .padding(bottom = 4.dp)
                    .background(
                      if (checked) MaterialTheme.colorScheme.primaryContainer
                      else MaterialTheme.colorScheme.surfaceContainerHigh,
                    )
                    .border(
                      if (checked) 2.dp else 1.dp,
                      if (checked) MaterialTheme.colorScheme.primary
                      else MaterialTheme.colorScheme.outlineVariant,
                    )
                    .clickable(enabled = !state.busy) { state.startStamp(stamp) }
                    .semantics {
                      this.selected = checked
                      contentDescription =
                        "${state.language.text("Place")} ${stamp.label(state.language)} · $type"
                    }
                    .padding(3.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                  val portrait = if (army) art?.portrait(slot, type) else null
                  val hasSprite =
                    if (army) art?.figure(slot, type) != null
                    else art?.building(slot, type, 0, 0) != null
                  if (portrait != null)
                    Image(
                      portrait,
                      null,
                      Modifier.height(61.dp).width(39.dp),
                      filterQuality = FilterQuality.None,
                    )
                  else if (art != null && hasSprite)
                    Canvas(Modifier.size(if (army) 56.dp else 68.dp)) {
                      drawStamp(art, stamp, 0f, 0f, size.minDimension / stamp.extent)
                    }
                  else
                    Icon(
                      if (army) Icons.Outlined.Shield else Icons.Outlined.Fort,
                      null,
                      Modifier.size(30.dp),
                      tint = playerColors.getOrElse(slot) { MaterialTheme.colorScheme.primary },
                    )
                  Text(
                    stamp.label(state.language),
                    Modifier.fillMaxWidth().padding(top = 3.dp).height(if (army) 30.dp else 18.dp),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = if (army) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                  )
                }
              }
              repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
          }
        }
      }
      VerticalScrollbar(
        rememberScrollbarAdapter(scroll),
        Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(5.dp),
      )
    }
  }
}
