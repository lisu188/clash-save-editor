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
import com.lis.clash.editor.*

@Composable
internal fun HealthBar(unit: UnitSnapshot) {
  LinearProgressIndicator(
    progress = { unit.health.coerceIn(0, 100) / 100f },
    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).height(4.dp),
    color =
      when {
        unit.health <= 25 -> MaterialTheme.colorScheme.error
        unit.health <= 60 -> Color(0xFFE2A53D)
        else -> Color(0xFF68984C)
      },
  )
}

@Composable
internal fun UnitOverview(owner: Int, unit: UnitSnapshot) {
  Row(
    Modifier.fillMaxWidth().padding(bottom = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    LocalArtwork.current?.portrait(owner, unit.type)?.let {
      Image(it, null, Modifier.width(47.dp).height(94.dp), filterQuality = FilterQuality.None)
      Spacer(Modifier.width(12.dp))
    }
    Column(Modifier.weight(1f)) {
      Text(
        LocalLanguage.current.unit(unit.type),
        style = MaterialTheme.typography.titleMedium,
      )
      if (unit.type in 31..32)
        Text("${tr("Quantity")} ${unit.health}", style = MaterialTheme.typography.bodyMedium)
      else {
        Text(
          if (LocalLanguage.current == UiLanguage.POLISH)
            "${unit.health}% PŻ  ·  ${unit.actionPoints} PA"
          else "${unit.health}% HP  ·  ${unit.actionPoints} AP",
          style = MaterialTheme.typography.bodyMedium,
        )
        HealthBar(unit)
        Text(
          "Morale ${unit.morale} · ${tr("Fatigue")} ${unit.fatigue}",
          style = MaterialTheme.typography.bodySmall,
        )
      }
      Text(
        "${tr("Status")} ${unit.statusLevel} · ${tr("Order")} ${unit.orderState}",
        style = MaterialTheme.typography.bodySmall,
      )
    }
  }
}

@Composable
internal fun GroupDeletion(state: EditorState, dismiss: () -> Unit) {
  val selection = remember { state.groupOnMap().map { it.id } }
  AlertDialog(
    onDismissRequest = dismiss,
    title = {
      Text(
        if (LocalLanguage.current == UiLanguage.POLISH)
          "Usunąć zaznaczone obiekty (${selection.size})?"
        else "Delete ${selection.size} formations?",
      )
    },
    text = {
      Text(tr("All units in these formations will also be removed. One undo restores the group."))
    },
    confirmButton = {
      Button(
        {
          if (
            state.executeGroup(
              selection.map { EditCommand.Delete(it) },
              "Delete ${selection.size} formations",
            )
          )
            state.selection = null
          dismiss()
        },
        enabled = !state.busy && selection.isNotEmpty(),
      ) {
        Text(tr("Delete group"))
      }
    },
    dismissButton = { TextButton(dismiss) { Text(tr("Cancel")) } },
  )
}

@Composable
internal fun GroupInspector(state: EditorState, modifier: Modifier) {
  val entities = state.groupOnMap()
  val ids = entities.map { it.id }
  val units = entities.flatMap { it.units }
  val eligible = units.filter { it.type in 0..34 && it.type !in 31..32 }
  val armies = entities.count { it.id.kind == RecordKind.ARMY }
  val active = state.snapshot.players.filter { it.active }
  var morale by remember(ids) { mutableStateOf("") }
  var fatigue by remember(ids) { mutableStateOf("") }
  val valid =
    (morale.isBlank() || morale.toIntOrNull() in 0..20) &&
      (fatigue.isBlank() || fatigue.toIntOrNull() in 0..100)
  val enabled = !state.busy && ids.isNotEmpty()
  Column(
    modifier.verticalScroll(rememberScrollState()).padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(9.dp),
  ) {
    SectionLabel("SELECTION")
    Text(
      if (LocalLanguage.current == UiLanguage.POLISH) "Obiekty · ${entities.size}"
      else "${entities.size} formations",
      style = MaterialTheme.typography.titleLarge,
    )
    Text(
      if (LocalLanguage.current == UiLanguage.POLISH)
        "Armie $armies  ·  Budynki ${entities.size-armies}  ·  Jednostki ${units.size}"
      else "$armies armies  ·  ${entities.size-armies} buildings  ·  ${units.size} units",
      style = MaterialTheme.typography.bodySmall,
    )
    if (ids.size != state.selectedIds.size)
      Text(
        tr("Hidden and removed objects are excluded."),
        style = MaterialTheme.typography.bodySmall,
      )
    if (entities.isNotEmpty()) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        MenuButton("Transfer to", Icons.Outlined.Flag, enabled && active.isNotEmpty()) { close ->
          active.forEach { player ->
            DropdownMenuItem(
              text = { Text(playerName(state, player.id.slot)) },
              leadingIcon = { PlayerDot(player.id.slot) },
              onClick = {
                close()
                val owner = player.id.slot
                if (
                  state.executeGroup(
                    ids.map { EditCommand.ChangeOwner(it, owner) },
                    "Transfer ${ids.size} formations to player #$owner",
                  )
                )
                  state.ownerFilter = null
              },
            )
          }
        }
        Spacer(Modifier.weight(1f))
        StudioIconButton("Delete selected formations", Icons.Outlined.DeleteOutline, enabled) {
          state.request = ActionRequest("deleteGroup")
        }
      }
      HorizontalDivider()
      SectionLabel("UNIT CONDITION")
      Text(
        if (LocalLanguage.current == UiLanguage.POLISH)
          "Jednostki do edycji · ${eligible.size}. Ilość ładunków pozostanie bez zmian."
        else "${eligible.size} editable units · Cargo quantities are preserved.",
        style = MaterialTheme.typography.bodySmall,
      )
      OutlinedButton(
        {
          state.executeGroup(
            ids.map { EditCommand.AdjustUnits(it, health = 100) },
            "Heal ${eligible.size} units",
          )
        },
        enabled = enabled && eligible.isNotEmpty(),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(tr("Heal to 100%"))
      }
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          morale,
          { morale = it },
          enabled = enabled,
          label = { Text(tr("Morale")) },
          placeholder = { Text("0–20") },
          modifier = Modifier.weight(1f),
          singleLine = true,
          isError = morale.isNotBlank() && morale.toIntOrNull() !in 0..20,
        )
        OutlinedTextField(
          fatigue,
          { fatigue = it },
          enabled = enabled,
          label = { Text(tr("Fatigue")) },
          placeholder = { Text("0–100") },
          modifier = Modifier.weight(1f),
          singleLine = true,
          isError = fatigue.isNotBlank() && fatigue.toIntOrNull() !in 0..100,
        )
      }
      Text(
        tr(
          if (valid) "Leave a field empty to preserve its value."
          else "Morale 0–20 · Fatigue 0–100",
        ),
        style = MaterialTheme.typography.labelSmall,
      )
      Button(
        {
          state.executeGroup(
            ids.map {
              EditCommand.AdjustUnits(
                it,
                morale = morale.toIntOrNull(),
                fatigue = fatigue.toIntOrNull(),
              )
            },
            "Adjust ${eligible.size} units",
          )
        },
        enabled =
          enabled &&
            eligible.isNotEmpty() &&
            valid &&
            (morale.isNotBlank() || fatigue.isNotBlank()),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(tr("Apply to selection"))
      }
      HorizontalDivider()
      for (entity in entities) {
        Row(
          Modifier.fillMaxWidth().clickable { state.showOnMap(entity.id) }.height(29.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          PlayerDot(entity.owner)
          Text(
            entity.name.ifBlank { state.language.text(recordLabel(entity.id)) },
            Modifier.weight(1f).padding(start = 7.dp),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text("${entity.row}, ${entity.column}", style = MaterialTheme.typography.bodySmall)
        }
      }
    }
    TextButton({ state.selection = null }) { Text(tr("Clear selection")) }
  }
}
