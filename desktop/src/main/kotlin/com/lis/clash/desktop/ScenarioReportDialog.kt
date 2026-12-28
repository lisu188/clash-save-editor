package com.lis.clash.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lis.clash.editor.*

@Composable
internal fun ScenarioReportDialog(state: EditorState, report: ScenarioReport) {
  val close = { state.report = null }
  val integrity = state.reportIntegrity
  Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(
      Modifier.widthIn(max = 880.dp).fillMaxWidth(.94f).heightIn(max = 680.dp).fillMaxHeight(.92f),
      shape = RoundedCornerShape(8.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
      Column(
        Modifier.fillMaxSize().artTexture(LocalArtwork.current, opacity = .06f).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Text(report.name, style = MaterialTheme.typography.titleLarge)
            Text(
              if (LocalLanguage.current == UiLanguage.POLISH)
                "${report.columns} × ${report.rows} · Tura ${report.turn} · " +
                  if (report.mission == -1) "Gra swobodna" else "Kampania ${report.mission}"
              else
                "${report.columns} × ${report.rows}  ·  Turn ${report.turn}  ·  " +
                  if (report.mission == -1) "Free game" else "Campaign ${report.mission}",
              style = MaterialTheme.typography.bodyMedium,
            )
          }
          QuietBadge("Read only")
          StudioIconButton("Close report", Icons.Outlined.Close, onClick = close)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          for (tab in listOf(false, true)) {
            FilterChip(
              selected = integrity == tab,
              onClick = { state.reportIntegrity = tab },
              label = { Text(tr(if (tab) "Save integrity" else "Scenario balance")) },
            )
          }
        }
        Box(Modifier.weight(1f)) {
          if (integrity) IntegrityDetails(state, report) else BalanceTable(state, report)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          TextButton({ copyDetails(state, report.text(), "Scenario report copied") }) {
            Text(tr("Copy report"))
          }
          Button(close) { Text(tr("Done")) }
        }
      }
    }
  }
}

@Composable
private fun IntegrityDetails(state: EditorState, report: ScenarioReport) {
  val scroll = rememberLazyListState()
  Box(Modifier.fillMaxSize()) {
    LazyColumn(
      Modifier.fillMaxSize().padding(end = 12.dp),
      state = scroll,
      verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
      item {
        Text(
          if (LocalLanguage.current == UiLanguage.POLISH)
            "Błędy · ${report.errors}    Ostrzeżenia · ${report.warnings}"
          else "${report.errors} errors  ·  ${report.warnings} warnings",
          style = MaterialTheme.typography.titleMedium,
          color =
            if (report.errors > 0) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.primary,
        )
        Text(
          tr(
            "Checks cover dimensions, players, formations, queued movement, occupancy, terrain and linked rules. Errors block playable export. Select a finding to inspect its record.",
          ),
          style = MaterialTheme.typography.bodyMedium,
        )
      }
      items(report.issues) { issue ->
        Row(
          Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(enabled = issue.recordId != null) {
              state.report = null
              issue.recordId?.let(state::inspectRecord)
            }
            .padding(9.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            if (issue.severity == IssueSeverity.ERROR) Icons.Outlined.ErrorOutline
            else Icons.Outlined.WarningAmber,
            null,
            tint =
              if (issue.severity == IssueSeverity.ERROR) MaterialTheme.colorScheme.error
              else MaterialTheme.colorScheme.tertiary,
          )
          Text(tr(issue.message), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
          if (issue.recordId != null)
            Text(
              tr(recordLabel(requireNotNull(issue.recordId))),
              style = MaterialTheme.typography.labelLarge,
            )
        }
      }
      item {
        SectionLabel("FILE STRUCTURE")
        Text(
          if (LocalLanguage.current == UiLanguage.POLISH)
            "DAT · Bajty · ${report.datSize} · 100 × 100 pól fizycznych"
          else "DAT · ${report.datSize} bytes  ·  100 × 100 physical tiles",
          style = MaterialTheme.typography.bodyMedium,
        )
        Text(
          tr("500 army slots  ·  100 building slots  ·  5 players"),
          style = MaterialTheme.typography.bodySmall,
        )
        Text(
          tr(
            "Active map dimensions control visible cells. The file always stores 100 cells per row.",
          ),
          style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(12.dp))
        SectionLabel("COMPANION RULES")
        Text(
          if (LocalLanguage.current == UiLanguage.POLISH)
            when {
              report.facSize == null -> "Brak pliku FAC"
              report.factCounts == null -> "Nie można odczytać powiązanego pliku FAC"
              else ->
                "FAC · Bajty · ${report.facSize} · Fakty · ${report.factCounts?.values?.sum()}"
            }
          else
            when {
              report.facSize == null -> "FAC is missing"
              report.factCounts == null -> "Unable to parse the companion FAC"
              else -> "FAC · ${report.facSize} bytes · ${report.factCounts?.values?.sum()} facts"
            },
          style = MaterialTheme.typography.bodyMedium,
        )
        Text(
          tr(
            "Rule-dependent edits require supported free-game facts. Campaign files keep their original objectives.",
          ),
          style = MaterialTheme.typography.bodySmall,
        )
      }
      items(report.factCounts.orEmpty().entries.toList()) { (kind, n) ->
        Row(
          Modifier.fillMaxWidth().padding(horizontal = 8.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(kind, style = MaterialTheme.typography.bodyMedium)
          Text(n.toString(), style = MaterialTheme.typography.labelLarge)
        }
      }
      item {
        Text(
          tr(
            "A clean report cannot establish executable compatibility. Verify an exported copy in Clash.",
          ),
          style = MaterialTheme.typography.bodySmall,
        )
      }
    }
    VerticalScrollbar(
      rememberScrollbarAdapter(scroll),
      Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
    )
  }
}

@Composable
private fun BalanceTable(state: EditorState, report: ScenarioReport) {
  val sides = report.players
  if (sides.isEmpty()) {
    Text(tr("Activate players to compare their starting positions."))
    return
  }
  val scroll = rememberScrollState()
  Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(end = 12.dp)) {
      Row(Modifier.fillMaxWidth().height(47.dp), verticalAlignment = Alignment.CenterVertically) {
        SectionLabel("ACTIVE PLAYERS", Modifier.width(153.dp))
        for (side in sides) Column(
          Modifier.weight(1f)
            .fillMaxHeight()
            .clickable {
              state.report = null
              state.inspectRecord(side.player.id)
            }
            .padding(horizontal = 4.dp),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            PlayerDot(side.player.id.slot)
            Text(
              side.player.name,
              Modifier.padding(start = 5.dp),
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Text(
            tr(if (side.player.human) "Human" else "Computer"),
            style = MaterialTheme.typography.labelSmall,
          )
        }
      }
      @Composable
      fun measure(label: String, count: (PlayerBalance) -> Number?) {
        val highest = sides.maxOf { count(it)?.toFloat() ?: 0f }.coerceAtLeast(1f)
        Row(Modifier.fillMaxWidth().height(35.dp), verticalAlignment = Alignment.CenterVertically) {
          Text(tr(label), Modifier.width(153.dp), style = MaterialTheme.typography.bodyMedium)
          for (side in sides) {
            val value = count(side)
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
              Text(
                value?.toString() ?: "—",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
              )
              val color =
                playerColors.getOrElse(side.player.id.slot) { MaterialTheme.colorScheme.primary }
              Box(Modifier.fillMaxWidth().height(4.dp).background(color.copy(alpha = .18f))) {
                Box(
                  Modifier.fillMaxWidth(((value?.toFloat() ?: 0f) / highest).coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(color),
                )
              }
            }
          }
        }
      }
      HorizontalDivider()
      measure("Armies") { it.armies }
      measure("Field units") { it.troops }
      measure("Garrison units") { it.garrison }
      measure("Buildings") { it.buildings }
      measure("Mean health (%)") { it.averageHealth }
      measure("Mean morale") { it.averageMorale }
      measure("Treasury") { it.treasury }
      measure("Population") { it.population }
      measure("Carried gold") { it.carriedGold }
      measure("Carried peasants") { it.carriedPeasants }
      Text(
        tr(
          "Each bar compares players on one row. Unit totals and averages exclude cargo. Carried amounts are raw quantities.",
        ),
        Modifier.padding(vertical = 10.dp),
        style = MaterialTheme.typography.bodySmall,
      )
      SectionLabel("UNIT COMPOSITION", Modifier.padding(vertical = 6.dp))
      for (type in sides.flatMap { it.roster.keys }.distinct().sorted()) measure(
        LocalLanguage.current.unit(type),
      ) {
        it.roster[type] ?: 0
      }
    }
    VerticalScrollbar(
      rememberScrollbarAdapter(scroll),
      Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
    )
  }
}
