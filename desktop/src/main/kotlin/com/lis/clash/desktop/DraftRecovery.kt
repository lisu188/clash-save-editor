package com.lis.clash.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lis.clash.editor.ProjectDraft
import java.nio.file.Path
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*

/** A fixed interval also covers continuous brush work, which may have no idle gap. */
@Composable
internal fun DraftAutosave(state: EditorState, directory: Path) {
  DisposableEffect(state) { onDispose { state.releaseDraft(discard = false) } }
  if (!state.hasDocument || !state.snapshot.dirty) return
  LaunchedEffect(state.document) {
    while (isActive) {
      delay(if (state.checkpointError == null) 2000L else 15000L)
      state.checkpoint(directory)
    }
  }
}

internal suspend fun EditorState.checkpoint(directory: Path) {
  if (!hasDocument || !snapshot.dirty || snapshot.revision == checkpointRevision) return
  val session = draft ?: ProjectDraft.newSession(directory).also { draft = it }
  val revision = snapshot.revision
  val write = session.prepareWrite(document)
  try {
    if (withContext(Dispatchers.IO) { write() } && draft === session) {
      checkpointRevision = revision
      checkpointError = null
    }
  } catch (cancelled: CancellationException) {
    throw cancelled
  } catch (failure: Exception) {
    if (draft === session) checkpointError = failure.message ?: failure.javaClass.simpleName
  }
}

@Composable
internal fun DraftPicker(
  state: EditorState,
  actions: EditorActions,
  drafts: List<ProjectDraft.Entry>,
) {
  val date = remember {
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())
  }
  AlertDialog(
    onDismissRequest = { state.drafts = null },
    icon = { Icon(Icons.Outlined.Restore, null) },
    title = { Text(tr("Recover unsaved work")) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (drafts.isEmpty()) Text(tr("No drafts are available for recovery."))
        else {
          Text(
            tr("Open a recovery copy as an unsaved project. Your original files stay untouched."),
          )
          LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
            items(drafts, key = { it.id.toString() }) { entry ->
              HorizontalDivider()
              Row(
                Modifier.fillMaxWidth().padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                  Text(
                    entry.name?.ifBlank { state.language.text("Untitled") }
                      ?: tr("Unreadable draft"),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(date.format(entry.modified), style = MaterialTheme.typography.bodySmall)
                  if (entry.name == null)
                    Text(
                      "${tr("File kept")} · draft-${entry.id}.recovery",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.error,
                    )
                }
                Button(
                  onClick = {
                    state.drafts = null
                    actions.restoreDraft(entry.id)
                  },
                  enabled = entry.name != null && !state.busy,
                ) {
                  Text(tr("Recover"))
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton({ state.drafts = null }) { Text(tr(if (drafts.isEmpty()) "Close" else "Later")) }
    },
  )
}
