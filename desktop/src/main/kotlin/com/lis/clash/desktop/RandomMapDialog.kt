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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lis.clash.editor.rmg.RandomMapPlan
import com.lis.clash.editor.rmg.export
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Path
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import kotlinx.coroutines.*

@Composable
internal fun RandomMapDialog(
  state: EditorState,
  actions: EditorActions,
  chooseParent: (UiLanguage) -> Path? = ::chooseExportFolder,
  copy: (String) -> Unit = {
    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(it), null)
  },
) {
  val scope = rememberCoroutineScope()
  val art = LocalArtwork.current
  val language = LocalLanguage.current
  var settings by remember { mutableStateOf(state.lastRandomMap ?: RandomSettings()) }
  val previousSeeds = remember { mutableStateListOf<Long>() }
  var layer by remember(settings.hd) { mutableStateOf(PreviewLayer.TERRAIN) }
  var seedText by remember { mutableStateOf(settings.plan.seed.toString()) }
  var name by remember { mutableStateOf("") }
  val seed = parseSeed(seedText)
  val request = seed?.let { settings.copy(plan = settings.plan.copy(seed = it)) }
  // An old preview can never be applied after a change of target, seed or options.
  var preview by remember(request, art) { mutableStateOf<RandomPreview?>(null) }
  var failure by remember(request) { mutableStateOf<String?>(null) }
  var status by remember(request) { mutableStateOf<String?>(null) }
  val enabled = !state.busy
  val close = { if (!state.busy) state.randomMapOpen = false }
  val scheme = MaterialTheme.colorScheme

  LaunchedEffect(request, art) {
    if (request == null) return@LaunchedEffect
    state.lastRandomMap = request
    delay(120)
    try {
      preview = withContext(Dispatchers.Default) { RandomPreview(request, art) }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (problem: Exception) {
      failure = problem.message ?: "Could not generate the map"
    }
  }

  fun submit() {
    val result = preview ?: return
    if (state.busy) return
    state.busy = true
    status = null
    failure = null
    scope.launch {
      try {
        val hd = result.hd
        if (hd != null) {
          val path =
            withContext(Dispatchers.IO) {
              val parent = chooseParent(language) ?: return@withContext null
              hd.export(parent.resolve("World200-${result.map.seed}"))
            } ?: return@launch
          status = language.text("Exported folder") + " · " + path
        } else {
          val (doc, snapshot) =
            withContext(Dispatchers.Default) {
              val classic = checkNotNull(result.classic)
              val doc = if (name.isBlank()) classic.create() else classic.create(name.trim())
              doc to doc.snapshot()
            }
          state.randomMapOpen = false
          actions.replaceWithGenerated {
            state.installTemplate(doc, snapshot)
            state.notice = "Random map · Seed ${result.map.seed}"
          }
        }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: FileAlreadyExistsException) {
        failure = "A folder with this seed already exists. Choose a different parent folder."
      } catch (_: java.nio.charset.CharacterCodingException) {
        failure = "Use a name that fits the game's character set."
      } catch (problem: Exception) {
        failure = problem.message ?: "Could not create the scenario"
      } finally {
        state.busy = false
      }
    }
  }

  fun copyValue(includeSettings: Boolean) {
    val plan = request?.plan ?: return
    try {
      copy(if (includeSettings) plan.code() else plan.seed.toString())
      failure = null
      status =
        if (includeSettings) language.text("Settings copied. Paste the code in the Seed field.")
        else language.text("Seed copied") + " · " + plan.seed
    } catch (_: Exception) {
      failure = if (includeSettings) "Could not copy the settings" else "Could not copy the seed"
    }
  }

  Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(
      Modifier.widthIn(max = 1110.dp).fillMaxWidth(.96f).heightIn(max = 806.dp).fillMaxHeight(.96f),
      shape = RoundedCornerShape(10.dp),
      color = scheme.surface,
      border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
      Column(
        Modifier.fillMaxSize()
          .artTexture(art, opacity = .06f)
          .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          EditorEmblem(compact = true)
          Text(
            tr("Random map generator"),
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleLarge,
          )
          GeneratorChoice(
            "Classic · 100 × 100",
            Icons.Outlined.Castle,
            !settings.hd,
            enabled,
            Modifier.width(180.dp),
          ) {
            settings = settings.copy(hd = false)
          }
          GeneratorChoice(
            "Clash HD · 200 × 200",
            Icons.Outlined.Landscape,
            settings.hd,
            enabled,
            Modifier.width(192.dp),
          ) {
            settings = settings.copy(hd = true)
          }
          StudioIconButton("Close generator", Icons.Outlined.Close, enabled, onClick = close)
        }
        HorizontalDivider(color = scheme.outlineVariant)
        Row(
          Modifier.fillMaxWidth().weight(1f),
          horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          val scroll = rememberScrollState()
          LaunchedEffect(settings.hd) { scroll.scrollTo(0) }
          Box(Modifier.weight(.93f).fillMaxHeight()) {
            Column(
              Modifier.fillMaxSize()
                .verticalScroll(scroll)
                .padding(end = 11.dp, top = 3.dp, bottom = 5.dp),
              verticalArrangement = Arrangement.spacedBy(11.dp),
            ) {
              Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                OutlinedTextField(
                  seedText,
                  { value ->
                    val text = value.trim()
                    val plan = RandomMapPlan.fromCode(text)
                    if (plan != null) {
                      settings = RandomSettings(plan)
                      seedText = plan.seed.toString()
                    } else seedText = text
                  },
                  Modifier.weight(1f),
                  label = { Text(tr("Seed")) },
                  singleLine = true,
                  enabled = enabled,
                  isError = seed == null,
                  trailingIcon = {
                    StudioIconButton(
                      "Copy seed",
                      Icons.Outlined.ContentCopy,
                      enabled && seed != null,
                      onClick = { copyValue(false) },
                    )
                  },
                )
                StudioIconButton(
                  "Previous seed",
                  Icons.Outlined.History,
                  enabled && previousSeeds.isNotEmpty(),
                ) {
                  seedText = previousSeeds.removeAt(previousSeeds.lastIndex).toString()
                }
                FilledTonalButton(
                  onClick = {
                    seed?.let { previousSeeds.add(it) }
                    seedText = randomSeed().toString()
                  },
                  enabled = enabled,
                  shape = RoundedCornerShape(6.dp),
                  contentPadding = PaddingValues(13.dp, 9.dp),
                ) {
                  Icon(Icons.Outlined.Casino, null, Modifier.size(18.dp))
                  Spacer(Modifier.width(7.dp))
                  Text(tr("Roll again"))
                }
              }
              if (settings.hd) World200Options()
              else {
                ClassicOptions(settings, enabled) { settings = it }
                OutlinedTextField(
                  name,
                  {
                    name = it
                    failure = null
                  },
                  Modifier.fillMaxWidth(),
                  label = { Text(tr("Scenario name")) },
                  singleLine = true,
                  enabled = enabled,
                  placeholder = { Text("Map ${seed ?: ""}") },
                  trailingIcon = {
                    Text(
                      "${name.length}/15",
                      Modifier.padding(end = 10.dp),
                      style = MaterialTheme.typography.labelMedium,
                    )
                  },
                  isError = name.length > 15,
                )
              }
            }
            VerticalScrollbar(
              rememberScrollbarAdapter(scroll),
              Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            )
          }
          VerticalDivider(color = scheme.outlineVariant)
          Box(Modifier.weight(1.13f).fillMaxHeight(), contentAlignment = Alignment.Center) {
            val result = preview
            if (result != null) PreviewMap(result, layer, { layer = it }, Modifier.fillMaxSize())
            else if (seed != null && failure == null) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                CircularProgressIndicator(Modifier.size(28.dp))
                Text(tr("Generating map…"), style = MaterialTheme.typography.bodyMedium)
              }
            } else Icon(Icons.Outlined.Map, null, Modifier.size(70.dp), tint = scheme.outline)
          }
        }
        HorizontalDivider(color = scheme.outlineVariant)
        Row(
          Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          val error =
            when {
              seed == null && seedText.startsWith("RMG") ->
                "Invalid settings. Copy a new code from a Classic map."
              seed == null -> "Enter a seed from 0 to 4294967295."
              !settings.hd && name.length > 15 -> "Use at most 15 characters."
              else -> failure
            }
          if (state.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
          Text(
            if (error != null) tr(error)
            else
              status
                ?: tr(
                  if (settings.hd) "Choose a parent folder for the World200 files."
                  else "Opens a new, editable scenario. Your saves stay untouched.",
                ),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = if (error != null) scheme.error else scheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          TextButton(onClick = close, enabled = enabled) {
            Text(tr(if (settings.hd) "Close" else "Cancel"))
          }
          OutlinedButton(
            onClick = { copyValue(!settings.hd) },
            enabled = enabled && preview != null,
            shape = RoundedCornerShape(6.dp),
          ) {
            Text(tr(if (settings.hd) "Copy seed" else "Copy settings"))
          }
          Button(
            onClick = ::submit,
            enabled = enabled && preview != null && (settings.hd || name.length <= 15),
            shape = RoundedCornerShape(6.dp),
          ) {
            Icon(
              if (settings.hd) Icons.Outlined.FolderOpen else Icons.Outlined.Map,
              null,
              Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(tr(if (settings.hd) "Export HD files…" else "Open in editor"))
          }
        }
      }
    }
  }
}

private fun chooseExportFolder(language: UiLanguage): Path? {
  var selected: Path? = null
  SwingUtilities.invokeAndWait {
    val chooser =
      JFileChooser().apply {
        dialogTitle = language.text("Choose a parent folder for the World200 files.")
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        isAcceptAllFileFilterUsed = false
      }
    if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION)
      selected = chooser.selectedFile.toPath()
  }
  return selected
}
