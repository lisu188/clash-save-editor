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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lis.clash.editor.*

internal data class ComparisonReview(
  val delta: SaveComparison,
  val reference: String,
  val revision: Long,
  val export: Boolean = false,
  val issues: List<ValidationIssue> = emptyList(),
)

private enum class ReviewFilter(val title: String) {
  ALL("All records"),
  ARMIES("Armies"),
  BUILDINGS("Buildings"),
  UNITS("Units"),
  PLAYERS("Players"),
  TILES("Tiles"),
  ORDERS("Movement orders"),
  UNKNOWN("Unresolved fields"),
  WORLD("World & options");

  fun accepts(change: RecordChange) =
    when (this) {
      ALL -> true
      ARMIES -> change.id.kind == RecordKind.ARMY
      BUILDINGS -> change.id.kind == RecordKind.BUILDING
      UNITS -> change.id.kind in listOf(RecordKind.ARMY_UNIT, RecordKind.BUILDING_UNIT)
      PLAYERS -> change.id.kind == RecordKind.PLAYER
      TILES -> change.id.kind == RecordKind.TILE
      ORDERS -> change.fields.any { it.label == "Movement orders" }
      UNKNOWN -> change.fields.any { it.unresolved }
      WORLD -> change.id.kind == RecordKind.SAVE || change.id.kind == RecordKind.OPTIONS
    }
}

/** Every row refers to a physical record in the current document, including inactive slots. */
@Composable
internal fun ReviewDialog(state: EditorState, review: ComparisonReview, actions: EditorActions) {
  val delta = review.delta
  var filter by remember(review) { mutableStateOf(ReviewFilter.ALL) }
  var query by remember(review) { mutableStateOf("") }
  val scroll = rememberLazyListState()
  val counts =
    remember(delta) {
      ReviewFilter.entries.associateWith { filter -> delta.records.count(filter::accepts) }
    }
  val records =
    remember(delta, query, filter, state.language) {
      val term = query.trim()
      delta.records.filter { change ->
        filter.accepts(change) &&
          (term.isEmpty() ||
            recordLabel(change.id).contains(term, true) ||
            state.language.text(recordLabel(change.id)).contains(term, true) ||
            change.fields.any { field ->
              field.label.contains(term, true) ||
                state.language.text(field.label).contains(term, true) ||
                field.offset.toString() == term ||
                field.before.contains(term, true) ||
                field.after.contains(term, true)
            })
      }
    }
  val errors = review.issues.count { it.severity == IssueSeverity.ERROR }
  val customSize = review.export && ValidationIssue.CUSTOM_MAP_SIZE in review.issues
  var acceptSize by remember(review) { mutableStateOf(false) }
  val current = !state.busy && review.revision == state.document.revision
  val canExport = current && errors == 0 && (!customSize || acceptSize)
  val dismiss = { state.review = null }
  LaunchedEffect(query, filter) { scroll.scrollToItem(0) }
  Dialog(
    onDismissRequest = dismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      Modifier.widthIn(max = 822.dp).fillMaxWidth(.94f).heightIn(max = 650.dp).fillMaxHeight(.92f),
      shape = RoundedCornerShape(8.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
      Column(
        Modifier.fillMaxSize().artTexture(LocalArtwork.current, opacity = .06f).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
      ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Text(
              tr(if (review.export) "Review export" else "Save comparison"),
              style = MaterialTheme.typography.titleLarge,
            )
            Text(
              "${review.reference}  →  ${state.snapshot.name} · ${tr("current")}",
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          StudioIconButton("Close review", Icons.Outlined.Close, onClick = dismiss)
        }
        Row(
          Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          for ((name, n) in
            listOf(
              "Records" to delta.records.size,
              "DAT bytes" to delta.changedBytes,
              "Movement orders" to delta.orders.size,
              "Unresolved fields" to delta.unresolved,
            )) {
            Column {
              Text(tr(name), style = MaterialTheme.typography.labelMedium)
              Text(
                n.toString(),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }
        }
        if (review.export)
          Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(
              if (review.issues.isEmpty()) Icons.Outlined.CheckCircle
              else if (errors == 0) Icons.Outlined.WarningAmber else Icons.Outlined.ErrorOutline,
              null,
              tint =
                if (errors == 0) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.error,
              modifier = Modifier.size(18.dp),
            )
            Text(
              if (LocalLanguage.current == UiLanguage.POLISH)
                if (review.issues.isEmpty()) "Weryfikacja zapisu zakończona pomyślnie"
                else "Błędy · $errors    Ostrzeżenia · ${review.issues.size-errors}"
              else if (review.issues.isEmpty()) "Playable save checks passed"
              else {
                val warnings = review.issues.size - errors
                val errorLabel = if (errors == 1) "error" else "errors"
                val warningLabel = if (warnings == 1) "warning" else "warnings"
                "$errors $errorLabel  ·  $warnings $warningLabel"
              },
              Modifier.weight(1f).padding(start = 6.dp),
              style = MaterialTheme.typography.labelLarge,
            )
            if (review.issues.isNotEmpty())
              TextButton({
                dismiss()
                state.bottomOpen = true
                state.bottomTab = 0
              }) {
                Text(tr("Inspect diagnostics"))
              }
          }
        if (customSize) {
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
          ) {
            Column(Modifier.fillMaxWidth().padding(10.dp, 6.dp)) {
              Text(
                tr(ValidationIssue.CUSTOM_MAP_SIZE.message),
                style = MaterialTheme.typography.bodyMedium,
              )
              Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(
                  Modifier.weight(1f).clickable(enabled = current) { acceptSize = !acceptSize },
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Checkbox(acceptSize, null, enabled = current, modifier = Modifier.size(20.dp))
                  Text(
                    "${tr("Keep this size")} · ${state.snapshot.mapWidth} × ${state.snapshot.mapHeight}",
                    style = MaterialTheme.typography.labelLarge,
                  )
                }
                OutlinedButton(
                  enabled = current,
                  onClick = {
                    if (!state.busy && review.revision == state.document.revision) {
                      dismiss()
                      if (
                        state.executeGroup(
                          listOf(EditCommand.ResizeMap(100, 100)),
                          "Resize map to 100 × 100",
                        )
                      )
                        actions.export()
                    }
                  },
                ) {
                  Text(tr("Expand to 100 × 100 and review"))
                }
              }
            }
          }
        }
        if (delta.companionChanged || delta.beforeEncoding != delta.afterEncoding) {
          Text(
            "FAC ${delta.beforeFacSize?:tr("absent")} → ${delta.afterFacSize?:tr("absent")} · ${delta.beforeEncoding} → ${delta.afterEncoding}",
            style = MaterialTheme.typography.bodySmall,
          )
        }
        Row(
          Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          MenuButton(filter.title, Icons.Outlined.FilterList) { close ->
            ReviewFilter.entries.forEach { item ->
              DropdownMenuItem(
                text = { Text(tr(item.title)) },
                trailingIcon = { Text(counts.getValue(item).toString()) },
                onClick = {
                  close()
                  filter = item
                },
              )
            }
          }
          OutlinedTextField(
            query,
            { query = it },
            Modifier.weight(1f),
            singleLine = true,
            placeholder = {
              Text(tr("Record, field, value or offset"), style = MaterialTheme.typography.bodySmall)
            },
            leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(18.dp)) },
          )
          Text(
            if (LocalLanguage.current == UiLanguage.POLISH) "Wyniki · ${records.size}"
            else "${records.size} results",
            style = MaterialTheme.typography.labelMedium,
          )
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
          LazyColumn(Modifier.fillMaxSize().padding(end = 9.dp), state = scroll) {
            if (delta.companionChanged && filter == ReviewFilter.ALL && query.isBlank()) {
              item {
                SectionLabel("COMPANION FACTS", Modifier.padding(vertical = 6.dp))
                if (delta.facLineEndingsOnly)
                  Text(
                    tr("Only FAC line endings changed"),
                    style = MaterialTheme.typography.bodySmall,
                  )
                else if (delta.facts == null)
                  Text(
                    tr("Unparsed FAC changes · Original bytes retained"),
                    style = MaterialTheme.typography.bodySmall,
                  )
                else if (delta.facts.isNullOrEmpty())
                  Text(
                    tr("Bytes changed without different fact counts or arguments."),
                    style = MaterialTheme.typography.bodySmall,
                  )
              }
              items(delta.facts.orEmpty()) { fact ->
                Text(
                  "${fact.name}  ·  −${fact.removed}  +${fact.added}",
                  style = MaterialTheme.typography.bodySmall,
                )
              }
            }
            if (records.isEmpty())
              item {
                Text(
                  tr(
                    when {
                      delta.identical -> "No changes in DAT, FAC or encoding."
                      delta.records.isEmpty() -> "No DAT bytes changed."
                      else -> "No matching records."
                    },
                  ),
                  Modifier.padding(vertical = 12.dp),
                  style = MaterialTheme.typography.bodyMedium,
                )
              }
            items(records) { entry ->
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
              Row(
                Modifier.fillMaxWidth()
                  .clickable { state.inspectRecord(entry.id) }
                  .semantics {
                    contentDescription =
                      "${state.language.text("Inspect")} ${state.language.text(recordLabel(entry.id))}"
                  }
                  .padding(vertical = 9.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  tr(recordLabel(entry.id)),
                  Modifier.weight(.85f),
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                )
                Column(Modifier.weight(3f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                  for (field in entry.fields) {
                    if (
                      filter == ReviewFilter.UNKNOWN && !field.unresolved ||
                        filter == ReviewFilter.ORDERS && field.label != "Movement orders"
                    )
                      continue
                    Row(
                      Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                      Column(Modifier.weight(1f)) {
                        Text(tr(field.label), style = MaterialTheme.typography.labelMedium)
                        Text(
                          "@${field.offset} · ${field.differentBytes} B",
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      }
                      Text(
                        if (field.label == "Movement orders") tr(field.before) else field.before,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                      )
                      Text("→", style = MaterialTheme.typography.labelLarge)
                      Text(
                        if (field.label == "Movement orders") tr(field.after) else field.after,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                      )
                    }
                  }
                }
                Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp))
              }
            }
          }
          VerticalScrollbar(
            rememberScrollbarAdapter(scroll),
            Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
          )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          TextButton({ copyDetails(state, delta.report(), "Comparison report copied") }) {
            Text(tr("Copy report"))
          }
          Spacer(Modifier.weight(1f))
          TextButton(dismiss) { Text(tr(if (review.export) "Cancel" else "Close")) }
          if (review.export)
            Button(
              {
                if (canExport && review.revision == state.document.revision && !state.busy) {
                  dismiss()
                  actions.confirmExport()
                }
              },
              enabled = canExport,
            ) {
              Text(tr("Choose export location…"))
            }
        }
      }
    }
  }
}
