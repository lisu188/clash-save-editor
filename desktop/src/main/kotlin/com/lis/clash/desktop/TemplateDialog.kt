package com.lis.clash.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lis.clash.UnitTypes
import com.lis.clash.editor.*
import kotlinx.coroutines.*

@Composable
internal fun TemplateDialog(state: EditorState) {
  var template by remember { mutableStateOf(ScenarioTemplate.DUEL) }
  var scenarioName by remember { mutableStateOf("Borderlands") }
  var columns by remember { mutableStateOf("100") }
  var rows by remember { mutableStateOf("100") }
  var road by remember { mutableStateOf(true) }
  var sand by remember { mutableStateOf(false) }
  var treasury by remember { mutableStateOf("200") }
  var population by remember { mutableStateOf("100") }
  var customCount by remember { mutableStateOf(3) }
  val players = remember {
    mutableStateListOf(
      *listOf("North", "South", "East", "West", "Center").map { StartingSide(it) }.toTypedArray(),
    )
  }
  val count =
    when (template) {
      ScenarioTemplate.CORNERS -> 4
      ScenarioTemplate.CUSTOM -> customCount
      else -> 2
    }
  var error by remember { mutableStateOf<String?>(null) }
  val enabled = !state.busy
  val close = { if (!state.busy) state.creatingScenario = false }
  val scope = rememberCoroutineScope()
  fun create() {
    if (state.busy) return
    state.busy = true
    error = null
    scope.launch {
      try {
        val starting =
          players.take(count).map { side ->
            val force = if (template == ScenarioTemplate.MIRRORED) players.first() else side
            side.copy(
              unitType = force.unitType,
              castleType = force.castleType,
              treasury = treasury.toLongOrNull() ?: -1,
              population = population.toIntOrNull() ?: -1,
            )
          }
        val plan =
          ScenarioPlan(
            scenarioName,
            template,
            columns.toIntOrNull() ?: 0,
            rows.toIntOrNull() ?: 0,
            starting,
            road,
            sand,
          )
        val (doc, snapshot) =
          withContext(Dispatchers.Default) {
            val doc = plan.create()
            doc to doc.snapshot()
          }
        state.installTemplate(doc, snapshot)
      } catch (failure: Exception) {
        error = failure.message ?: "Check the scenario settings"
      } finally {
        state.busy = false
      }
    }
  }
  Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(
      Modifier.widthIn(max = 930.dp).fillMaxWidth(.94f).heightIn(max = 666.dp).fillMaxHeight(.94f),
      shape = RoundedCornerShape(8.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
      Column(
        Modifier.fillMaxSize().artTexture(LocalArtwork.current, opacity = .06f).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          EditorEmblem(compact = true)
          Text(
            tr("New scenario from template"),
            Modifier.weight(1f).padding(start = 12.dp),
            style = MaterialTheme.typography.titleLarge,
          )
          StudioIconButton("Close templates", Icons.Outlined.Close, enabled, onClick = close)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          for (item in ScenarioTemplate.entries) {
            val on = template == item
            Row(
              Modifier.weight(1f)
                .height(40.dp)
                .background(
                  if (on) MaterialTheme.colorScheme.primaryContainer
                  else MaterialTheme.colorScheme.surfaceContainerHigh,
                )
                .clickable(enabled = enabled) {
                  template = item
                  error = null
                }
                .semantics { selected = on },
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.Center,
            ) {
              Icon(
                when (item) {
                  ScenarioTemplate.DUEL -> Icons.Outlined.People
                  ScenarioTemplate.CORNERS -> Icons.Outlined.GridView
                  ScenarioTemplate.MIRRORED -> Icons.Outlined.Flip
                  ScenarioTemplate.CUSTOM -> Icons.Outlined.Tune
                },
                null,
                Modifier.size(18.dp),
              )
              Text(
                tr(item.title),
                Modifier.padding(start = 7.dp),
                style = MaterialTheme.typography.labelLarge,
              )
            }
          }
        }
        Row(
          Modifier.weight(1f).fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
          Column(
            Modifier.weight(.85f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            SectionLabel("WORLD")
            OutlinedTextField(
              scenarioName,
              { scenarioName = it },
              label = { Text(tr("Scenario name")) },
              enabled = enabled,
              modifier = Modifier.fillMaxWidth(),
              singleLine = true,
            )
            Dimensions(columns, rows, { columns = it }, { rows = it }, enabled)
            Text(
              tr("16–100 tiles per side · 100 × 100 recommended for Clash"),
              style = MaterialTheme.typography.labelSmall,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              for ((id, title) in listOf(0 to "Grassland", 4 to "Sand")) {
                FilterChip(
                  selected = sand == (id == 4),
                  onClick = { sand = id == 4 },
                  label = { Text(tr(title)) },
                  enabled = enabled,
                  leadingIcon = {
                    val sprite = LocalArtwork.current?.tiles?.get(id)
                    if (sprite == null)
                      Box(
                        Modifier.size(16.dp)
                          .background(if (id == 4) Color(0xFFD8BC7B) else terrainColor(id)),
                      )
                    else Image(sprite, null, Modifier.size(18.dp))
                  },
                )
              }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              Checkbox(road, { road = it }, enabled = enabled)
              Text(
                tr("Connect starting positions with roads"),
                style = MaterialTheme.typography.bodyMedium,
              )
            }
            SectionLabel("RESOURCES PER PLAYER")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedTextField(
                treasury,
                { treasury = it },
                label = { Text(tr("Treasury")) },
                enabled = enabled,
                modifier = Modifier.weight(1f),
                singleLine = true,
              )
              OutlinedTextField(
                population,
                { population = it },
                label = { Text(tr("Population")) },
                enabled = enabled,
                modifier = Modifier.weight(1f),
                singleLine = true,
              )
            }
          }
          VerticalDivider()
          Column(Modifier.weight(1.2f).fillMaxHeight()) {
            Row(
              Modifier.fillMaxWidth().height(33.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              SectionLabel("STARTING POSITIONS", Modifier.weight(1f))
              if (template == ScenarioTemplate.CUSTOM)
                MenuButton(
                  if (state.language == UiLanguage.POLISH) "Gracze · $count" else "$count players",
                  Icons.Outlined.People,
                  enabled,
                ) { dismiss ->
                  for (n in 2..5) DropdownMenuItem(
                    text = {
                      Text(if (state.language == UiLanguage.POLISH) "Gracze · $n" else "$n players")
                    },
                    onClick = {
                      customCount = n
                      dismiss()
                    },
                  )
                }
              else
                Text(
                  if (state.language == UiLanguage.POLISH) "Gracze · $count" else "$count players",
                  style = MaterialTheme.typography.labelLarge,
                )
            }
            val scroll = rememberScrollState()
            Box(Modifier.weight(1f)) {
              Column(
                Modifier.fillMaxWidth().verticalScroll(scroll).padding(end = 9.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
              ) {
                for (i in 0 until count) {
                  val player = players[i]
                  val linked = template == ScenarioTemplate.MIRRORED && i > 0
                  val side = if (linked) players[0] else player
                  val art = LocalArtwork.current
                  Column(
                    Modifier.fillMaxWidth()
                      .background(MaterialTheme.colorScheme.surfaceContainerLow)
                      .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                  ) {
                    Row(
                      Modifier.fillMaxWidth(),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                      val flag = art?.flags?.get(i)
                      if (flag != null)
                        Image(flag, null, Modifier.size(22.dp), filterQuality = FilterQuality.None)
                      else PlayerDot(i)
                      OutlinedTextField(
                        player.name,
                        { players[i] = player.copy(name = it) },
                        label = { Text(tr("Player $i")) },
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                      )
                      FilterChip(
                        selected = player.human,
                        onClick = { players[i] = player.copy(human = !player.human) },
                        enabled = enabled,
                        label = { Text(tr(if (player.human) "Human" else "Computer")) },
                      )
                    }
                    Row(
                      Modifier.fillMaxWidth(),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                      if (art != null)
                        Canvas(Modifier.size(45.dp)) {
                          drawStamp(
                            art,
                            PlacementStamp(i, false, side.castleType),
                            0f,
                            0f,
                            size.minDimension / 2f,
                          )
                        }
                      Column(Modifier.weight(1f)) {
                        if (linked)
                          Text(
                            tr("Matches the first player's forces"),
                            style = MaterialTheme.typography.labelMedium,
                          )
                        else
                          MenuButton(
                            if (side.castleType == 1) "Fortress" else "Castle",
                            Icons.Outlined.Fort,
                            enabled,
                          ) { dismiss ->
                            for (type in 1..2) DropdownMenuItem(
                              text = { Text(tr(if (type == 1) "Fortress" else "Castle")) },
                              onClick = {
                                players[i] = player.copy(castleType = type)
                                dismiss()
                              },
                            )
                          }
                        if (!linked)
                          MenuButton(
                            state.language.unit(side.unitType),
                            Icons.Outlined.Shield,
                            enabled,
                          ) { dismiss ->
                            for (unit in UnitTypes.all) DropdownMenuItem(
                              text = { Text(state.language.unit(unit.id)) },
                              leadingIcon = {
                                art?.portrait(i, unit.id)?.let {
                                  Image(it, null, Modifier.size(26.dp, 38.dp))
                                }
                              },
                              onClick = {
                                players[i] = player.copy(unitType = unit.id)
                                dismiss()
                              },
                            )
                          }
                      }
                      art?.portrait(i, side.unitType)?.let {
                        Image(
                          it,
                          null,
                          Modifier.size(35.dp, 65.dp),
                          filterQuality = FilterQuality.None,
                        )
                      }
                    }
                  }
                }
              }
              VerticalScrollbar(
                rememberScrollbarAdapter(scroll),
                Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
              )
            }
          }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
          Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            tr(error ?: "Each player starts with a stronghold and a field army."),
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color =
              if (error != null) MaterialTheme.colorScheme.error
              else MaterialTheme.colorScheme.onSurfaceVariant,
          )
          TextButton(close, enabled = enabled) { Text(tr("Cancel")) }
          Button(::create, enabled = enabled) {
            Text(tr(if (enabled) "Create map" else "Creating…"))
          }
        }
      }
    }
  }
}

@Composable
private fun Dimensions(
  columns: String,
  rows: String,
  onColumns: (String) -> Unit,
  onRows: (String) -> Unit,
  enabled: Boolean,
) {
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    OutlinedTextField(
      columns,
      onColumns,
      label = { Text(tr("Columns")) },
      enabled = enabled,
      modifier = Modifier.weight(1f),
      singleLine = true,
    )
    OutlinedTextField(
      rows,
      onRows,
      label = { Text(tr("Rows")) },
      enabled = enabled,
      modifier = Modifier.weight(1f),
      singleLine = true,
    )
  }
}

@Composable
internal fun MapSettingsDialog(state: EditorState) {
  val properties =
    remember(state.document, state.snapshot.revision) {
      state.document.properties(RecordId(RecordKind.SAVE)).associate { it.name to it.value }
    }
  var columns by remember { mutableStateOf(state.snapshot.mapWidth.toString()) }
  var rows by remember { mutableStateOf(state.snapshot.mapHeight.toString()) }
  var turn by remember { mutableStateOf(properties["turnOwnerPlayerIndex"] ?: "0") }
  var player by remember { mutableStateOf(properties["viewedPlayerIndex"] ?: "0") }
  val choices =
    state.snapshot.players
      .filter { it.active }
      .map { it.id.slot.toString() to playerName(state, it.id.slot) }
  var error by remember { mutableStateOf<String?>(null) }
  val dismiss = { state.editingBounds = false }
  AlertDialog(
    onDismissRequest = dismiss,
    title = { Text(tr("Map size and turn")) },
    text = {
      Column(
        Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          tr(
            "Resize from the top left. Original tile records remain in the file. Move any affected formations and remove outlying sites before shrinking.",
          ),
        )
        Dimensions(columns, rows, { columns = it }, { rows = it }, !state.busy)
        if (columns.toIntOrNull() != 100 || rows.toIntOrNull() != 100)
          Text(
            tr(ValidationIssue.CUSTOM_MAP_SIZE.message),
            style = MaterialTheme.typography.bodySmall,
          )
        if (choices.isNotEmpty()) {
          DialogChoice("Turn owner", turn, choices, !state.busy, { turn = it })
          DialogChoice("Viewed player", player, choices, !state.busy, { player = it })
        }
        error?.let { Text(tr(it), color = MaterialTheme.colorScheme.error) }
      }
    },
    dismissButton = { TextButton(dismiss) { Text(tr("Cancel")) } },
    confirmButton = {
      Button(
        {
          val commands = mutableListOf<EditCommand>()
          if (
            columns.toIntOrNull() != state.snapshot.mapWidth ||
              rows.toIntOrNull() != state.snapshot.mapHeight
          )
            commands += EditCommand.ResizeMap(columns.toIntOrNull() ?: 0, rows.toIntOrNull() ?: 0)
          if (
            choices.isNotEmpty() &&
              (turn != properties["turnOwnerPlayerIndex"] ||
                player != properties["viewedPlayerIndex"])
          )
            commands +=
              EditCommand.TurnPlayers(turn.toIntOrNull() ?: -1, player.toIntOrNull() ?: -1)
          if (commands.isEmpty() || state.executeGroup(commands, "Map settings · $columns × $rows"))
            dismiss()
          else {
            error = state.error
            state.error = null
          }
        },
        enabled = !state.busy,
      ) {
        Text(tr("Apply"))
      }
    },
  )
}

@Composable
internal fun BuildingSchemeControl(state: EditorState, entity: EntitySnapshot) {
  val facts =
    remember(state.document, state.snapshot.revision, entity.id) {
      runCatching {
        state.document
          .facBytes()
          ?.let(FacDocument::parse)
          ?.forms
          ?.map { it.atoms }
          ?.filter { it.size == 4 && it[0] == "schemat" && it[2] == entity.id.slot.toString() }
      }
        .getOrNull()
    }
  val label =
    when (facts?.size) {
      null -> "Unavailable"
      0 -> "None"
      1 -> facts.single().last()
      else -> "Multiple"
    }
  MenuButton(
    "${tr("FAC scheme")} · ${tr(label)}",
    Icons.Outlined.AccountTree,
    !state.busy && facts != null,
  ) { close ->
    for (value in 0..3) DropdownMenuItem(
      text = { Text(if (value == 0) tr("No scheme") else "${tr("Scheme")} $value") },
      onClick = {
        close()
        state.execute(
          EditCommand.BuildingScheme(entity.id, value.takeIf { it > 0 }),
          "Updated building scheme",
        )
      },
    )
  }
}
