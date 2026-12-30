package com.lis.clash.desktop

import androidx.compose.runtime.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.lis.clash.editor.PendingSaveSlotRecoveryException
import com.lis.clash.editor.ProjectDraft
import com.lis.clash.editor.ProjectIO
import com.lis.clash.editor.SaveDocument
import com.lis.clash.editor.SaveSlotIO
import com.lis.clash.editor.compareSaves
import java.awt.Robot
import java.nio.file.Files
import java.nio.file.Path
import java.util.prefs.Preferences
import javax.imageio.ImageIO
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.filechooser.FileNameExtensionFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class EditorActions(
  val newDocument: () -> Unit,
  val open: () -> Unit,
  val openRecent: (String) -> Unit,
  val saveProject: () -> Unit,
  val export: () -> Unit,
  val close: () -> Unit,
  val rememberLanguage: (String) -> Unit = {},
  val recover: () -> Unit = {},
  val browseDrafts: () -> Unit = {},
  val restoreDraft: (java.util.UUID) -> Unit = {},
  val loadArtwork: (Path?, Int) -> Unit = { _, _ -> },
  val toggleArtwork: () -> Unit = {},
  val toggleRememberInstaller: () -> Unit = {},
  val compare: () -> Unit = {},
  val pending: () -> Unit = {},
  val confirmExport: () -> Unit = {},
  val newFromTemplate: () -> Unit = {},
  val replaceWithGenerated: (() -> Unit) -> Unit = { it() },
)

internal fun installerPreference(
  previous: String?,
  path: Path,
  remember: Boolean,
  selectingFile: Boolean,
): String? = if (!selectingFile) previous else if (remember) path.toString() else null

fun main(args: Array<String>) = application {
  val preferences = remember { Preferences.userNodeForPackage(EditorState::class.java) }
  val state = remember {
    EditorState().apply { language = UiLanguage.fromCode(preferences.get("language", "en")) }
  }
  val scope = rememberCoroutineScope()
  val unsavedChanges = remember { UnsavedChangesGuard() }
  val recoveryDir = remember {
    Path.of(System.getProperty("user.home"), ".clash-save-editor", "recovery")
  }
  val smokePath = args.option("--smoke")
  val requestGuarded: (() -> Unit) -> Unit = { action ->
    unsavedChanges.request(state.hasDocument && state.document.dirty, action)
  }
  fun error(failure: Exception) {
    state.error = failure.message ?: failure.javaClass.simpleName
    state.notice =
      if (state.hasDocument) "Operation failed · Your document is still open"
      else "Unable to open file · Choose another save or create a scenario"
  }
  fun browseDrafts(automatic: Boolean = false) {
    if (state.busy || !state.hasInstaller) return
    state.busy = true
    scope.launch {
      try {
        val entries = withContext(Dispatchers.IO) { ProjectDraft.available(recoveryDir) }
        if (!automatic || entries.isNotEmpty()) state.drafts = entries
      } catch (failure: Exception) {
        state.error = "Unable to list drafts · ${failure.message}"
      } finally {
        state.busy = false
      }
    }
  }
  fun restoreDraft(id: java.util.UUID) {
    if (state.busy || !state.hasInstaller) return
    state.busy = true
    scope.launch {
      var pending: ProjectDraft? = null
      try {
        val (restored, snapshot) =
          withContext(Dispatchers.IO) {
            val restored = ProjectDraft.restore(recoveryDir, id)
            pending = restored.draft
            restored to restored.document.snapshot()
          }
        state.restoreDraft(restored, snapshot)
        pending = null
      } catch (failure: Exception) {
        error(failure)
      } finally {
        state.busy = false
        pending?.close()
      }
    }
  }
  fun load(path: Path) {
    if (state.busy) return
    state.busy = true
    scope.launch {
      state.notice = "Opening ${path.fileName}…"
      try {
        val isProject = path.toString().endsWith(".clashproj", true)
        val (document, snapshot) =
          withContext(Dispatchers.IO) {
            val document = if (isProject) ProjectIO.load(path) else SaveSlotIO.load(path)
            document to document.snapshot()
          }
        state.install(document, path, if (isProject) path else null, snapshot)
      } catch (failure: Exception) {
        if (failure is PendingSaveSlotRecoveryException) {
          state.recoveryPath = failure.slotPath
          state.notice = "Interrupted game save detected · Recovery is available"
        } else error(failure)
      } finally {
        state.busy = false
      }
    }
  }
  fun save(after: (() -> Unit)? = null) {
    if (state.busy || !state.hasDocument) return
    state.busy = true
    scope.launch {
      var completed = false
      try {
        val path =
          state.projectPath
            ?: withContext(Dispatchers.IO) {
              chooseFile(
                  state.language,
                  true,
                  "Save editor project",
                  "clashproj",
                  suggestedName(state.snapshot.name, "clashproj"),
                  state.sourcePath,
                )
                ?.path
            }
            ?: return@launch
        val document = state.document
        val copy = document.detachedCopy()
        withContext(Dispatchers.IO) { ProjectIO.save(copy, path) }
        document.markSaved()
        state.projectPath = path
        state.rememberPath(path)
        state.refresh("Project saved · ${path.fileName}")
        completed = true
      } catch (failure: Exception) {
        error(failure)
      } finally {
        state.busy = false
      }
      if (completed) after?.invoke()
    }
  }
  suspend fun loadArtwork(path: Path?, set: Int, manual: Boolean) {
    if (state.loadingArtwork) return
    state.loadingArtwork = true
    state.installProgress = 0
    try {
      val chosen =
        path
          ?: withContext(Dispatchers.IO) {
            chooseInstaller(state.artwork?.installer, state.language)
          }
          ?: return
      state.setupError = null
      val loaded =
        withContext(Dispatchers.IO) {
          ClashArtwork.load(chosen, set) { percent -> state.installProgress = percent }
        }
      state.artworkVisible = manual || preferences.getBoolean("artworkVisible", true)
      val previous = preferences.get("gogInstaller", null)
      val selectingFile = state.artwork == null || path == null
      state.artwork = loaded
      if (manual) {
        val next =
          installerPreference(previous, loaded.installer, state.rememberInstaller, selectingFile)
        if (next != previous) {
          if (next == null) preferences.remove("gogInstaller")
          else preferences.put("gogInstaller", next)
        }
        preferences.putInt("artworkSet", set)
        preferences.putBoolean("artworkVisible", true)
      } else state.rememberInstaller = previous == loaded.installer.toString()
    } catch (failure: Exception) {
      val message = failure.message ?: "Unable to read the selected installer"
      if (state.artwork == null) state.setupError = message else state.error = message
    } finally {
      state.loadingArtwork = false
    }
  }
  fun review(compareFile: Boolean = false, export: Boolean = false) {
    if (state.busy || !state.hasDocument || state.review != null) return
    state.busy = true
    scope.launch {
      try {
        val path =
          if (compareFile)
            withContext(Dispatchers.IO) {
              chooseFile(
                  state.language,
                  false,
                  "Compare with an earlier save or project",
                  null,
                  null,
                  state.sourcePath,
                )
                ?.path
            } ?: return@launch
          else null
        val current = state.document
        val baseline = requireNotNull(state.exportBaseline)
        val changes =
          withContext(Dispatchers.IO) {
            val before =
              when {
                path == null -> baseline
                path.toString().endsWith(".clashproj", true) -> ProjectIO.load(path)
                else -> SaveSlotIO.load(path)
              }
            compareSaves(before, current)
          }
        val issues = if (export) state.runExportChecks() else emptyList()
        state.review =
          ComparisonReview(
            changes,
            path?.fileName?.toString() ?: state.baselineLabel,
            current.revision,
            export,
            issues,
          )
      } catch (failure: Exception) {
        error(failure)
      } finally {
        state.busy = false
      }
    }
  }
  val actions =
    EditorActions(
      rememberLanguage = { preferences.put("language", it) },
      loadArtwork = { path, set ->
        scope.launch { loadArtwork(path, set, true) }
      },
      toggleRememberInstaller = {
        state.artwork?.let { art ->
          if (state.rememberInstaller) preferences.remove("gogInstaller")
          else preferences.put("gogInstaller", art.installer.toString())
          state.rememberInstaller = !state.rememberInstaller
        }
      },
      toggleArtwork = {
        state.artworkVisible = !state.artworkVisible
        preferences.putBoolean("artworkVisible", state.artworkVisible)
      },
      newFromTemplate = { if (!state.busy) requestGuarded { state.creatingScenario = true } },
      replaceWithGenerated = requestGuarded,
      newDocument = {
        if (!state.busy) requestGuarded { state.install(SaveDocument.newScenario()) }
      },
      open = {
        if (!state.busy)
          requestGuarded {
            scope.launch {
              state.busy = true
              var path: Path? = null
              try {
                path =
                  withContext(Dispatchers.IO) {
                    chooseFile(
                        state.language,
                        false,
                        "Open Clash save or project",
                        null,
                        null,
                        state.sourcePath,
                      )
                      ?.path
                  }
              } catch (failure: Exception) {
                error(failure)
              } finally {
                state.busy = false
              }
              path?.let { load(it) }
            }
          }
      },
      openRecent = { path -> requestGuarded { load(Path.of(path)) } },
      saveProject = { save() },
      compare = { review(compareFile = true) },
      pending = { review() },
      export = { review(export = true) },
      confirmExport = {
        if (!state.busy && state.hasDocument) {
          state.busy = true
          scope.launch {
            try {
              val issues = state.runExportChecks()
              val errors = issues.filter { it.severity.name == "ERROR" }
              if (errors.isNotEmpty()) {
                state.error =
                  "Resolve these issues before exporting a playable save:\n\n" +
                    errors.joinToString("\n") { "• ${it.message}" }
                state.bottomOpen = true
                state.bottomTab = 0
                return@launch
              }
              val exportName =
                state.sourcePath
                  ?.fileName
                  ?.toString()
                  ?.takeIf { it.endsWith(".dat", true) }
                  ?.substringBeforeLast('.')
                  ?.let { "$it-edited.dat" } ?: "0.dat"
              val choice =
                withContext(Dispatchers.IO) {
                  chooseFile(
                    state.language,
                    true,
                    "Export game save slot (DAT + FAC)",
                    "dat",
                    exportName,
                    state.sourcePath,
                  )
                } ?: return@launch
              val result =
                withContext(Dispatchers.IO) {
                  SaveSlotIO.export(state.document, choice.path, choice.approvedReplacements)
                }
              state.exported(result.datPath)
              state.refresh(
                "Game save exported · ${result.datPath.fileName} + FAC${if (result.backups.isNotEmpty()) " · ${result.backups.size} recovery backup(s) kept" else ""}",
              )
            } catch (failure: Exception) {
              error(failure)
            } finally {
              state.busy = false
            }
          }
        }
      },
      close = {
        if (!state.busy)
          requestGuarded {
            state.releaseDraft(discard = true)
            exitApplication()
          }
      },
      browseDrafts = { browseDrafts() },
      restoreDraft = { id -> if (!state.busy) requestGuarded { restoreDraft(id) } },
      recover = {
        val path = state.recoveryPath
        if (!state.busy && path != null) {
          state.busy = true
          scope.launch {
            try {
              val restored =
                withContext(Dispatchers.IO) {
                  SaveSlotIO.recoverAndLoad(path)?.let { it to it.snapshot() }
                }
              state.completeRecovery(path, restored)
            } catch (failure: Exception) {
              state.recoveryPath = null
              error(failure)
            } finally {
              state.busy = false
            }
          }
        }
      },
    )
  Window(
    onCloseRequest = actions.close,
    title =
      if (state.hasDocument)
        "${if (state.snapshot.dirty) "● " else ""}${state.snapshot.name.ifBlank { state.language.text("Untitled") }} — ${state.language.text("Unofficial Clash Save Editor")}"
      else
        "${state.language.text("Welcome")} — ${state.language.text("Unofficial Clash Save Editor")}",
    state = rememberWindowState(width = 1440.dp, height = 960.dp),
    onKeyEvent = { event ->
      if (
        state.hasInstaller &&
          event.type == KeyEventType.KeyDown &&
          event.isCtrlPressed &&
          !state.busy &&
          state.drafts == null &&
          state.review == null &&
          state.report == null &&
          !state.creatingScenario &&
          !state.randomMapOpen &&
          !unsavedChanges.confirmationRequired &&
          !state.editingBounds &&
          state.request == null &&
          state.error == null
      ) {
        when (event.key) {
          Key.O -> {
            actions.open()
            true
          }
          Key.N -> {
            if (event.isShiftPressed) state.randomMapOpen = true else actions.newDocument()
            true
          }
          Key.S ->
            if (state.hasDocument) {
              if (event.isShiftPressed) actions.export() else actions.saveProject()
              true
            } else false
          Key.Z ->
            if (state.hasDocument) {
              if (event.isShiftPressed) state.redo() else state.undo()
              true
            } else false
          Key.Y ->
            if (state.hasDocument) {
              state.redo()
              true
            } else false
          else -> false
        }
      } else false
    },
  ) {
    LaunchedEffect(Unit) {
      window.minimumSize = java.awt.Dimension(980, 700)
      val supplied = "--gog-installer" in args
      val configured =
        if (supplied) args.option("--gog-installer") else preferences.get("gogInstaller", null)
      state.rememberInstaller = !supplied
      if (configured != null || supplied) {
        val path = runCatching { Path.of(requireNotNull(configured)) }.getOrNull()
        if (path == null) state.setupError = GogGraphics.INVALID
        else loadArtwork(path, preferences.getInt("artworkSet", 1).coerceIn(1, 3), false)
      }
    }
    LaunchedEffect(state.hasInstaller) {
      if (!state.hasInstaller) return@LaunchedEffect
      if (smokePath == null) browseDrafts(automatic = true)
      else {
        state.busy = true
        try {
          val path = Path.of(smokePath)
          val (doc, snapshot) =
            withContext(Dispatchers.IO) {
              val document =
                if (smokePath.endsWith(".clashproj", true)) ProjectIO.load(path)
                else SaveSlotIO.load(path)
              document to document.snapshot()
            }
          state.install(doc, path, preparedSnapshot = snapshot, rememberSource = false)
        } catch (failure: Exception) {
          error(failure)
        } finally {
          state.busy = false
        }
      }
      val screenshot = args.option("--screenshot")
      if (screenshot != null) {
        window.isAlwaysOnTop = true
        window.toFront()
        window.requestFocus()
        // Await multiple rendered frames, then capture the actual application window.
        repeat(3) { withFrameNanos {} }
        delay(1800)
        val bounds = window.bounds
        try {
          withContext(Dispatchers.IO) {
            val path = Path.of(screenshot).toAbsolutePath()
            path.parent?.let { Files.createDirectories(it) }
            ImageIO.write(Robot().createScreenCapture(bounds), "png", path.toFile())
          }
          println("COMPOSE_SMOKE_CAPTURED $screenshot")
        } catch (failure: Exception) {
          System.err.println("COMPOSE_SMOKE_FAILED ${failure.message}")
        }
        exitApplication()
      }
    }
    if (state.hasInstaller && smokePath == null) DraftAutosave(state, recoveryDir)
    if (!state.hasInstaller) InstallerScreen(state, actions)
    else
      EditorWindow(
        state,
        actions,
        unsavedChanges.confirmationRequired,
        onDiscard = unsavedChanges::discard,
        onCancelDiscard = unsavedChanges::cancel,
        onSaveAndContinue = { unsavedChanges.saveAndContinue { next -> save(next) } },
      )
  }
}

private fun Array<String>.option(name: String): String? =
  indexOf(name).takeIf { it >= 0 }?.let { getOrNull(it + 1) }

private fun suggestedName(name: String, extension: String) =
  name.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { "scenario" } + "." + extension

internal data class FileChoice(val path: Path, val approvedReplacements: Set<Path> = emptySet())

private fun chooseInstaller(previous: Path?, language: UiLanguage): Path? {
  var selected: Path? = null
  SwingUtilities.invokeAndWait {
    val dialog =
      JFileChooser(previous?.parent?.toFile()).apply {
        dialogTitle = language.text("Choose the Clash GOG offline installer")
        approveButtonText = language.text("Open")
        fileSelectionMode = JFileChooser.FILES_ONLY
        fileFilter =
          FileNameExtensionFilter(language.text("Clash GOG offline installer (*.exe)"), "exe")
      }
    if (dialog.showOpenDialog(null) == JFileChooser.APPROVE_OPTION)
      selected = dialog.selectedFile.toPath()
  }
  return selected
}

private fun chooseFile(
  language: UiLanguage,
  save: Boolean,
  title: String,
  extension: String?,
  filename: String?,
  previous: Path?,
): FileChoice? {
  var result: FileChoice? = null
  SwingUtilities.invokeAndWait {
    val chooser =
      JFileChooser(previous?.parent?.toFile()).apply {
        dialogTitle = language.text(title)
        approveButtonText = language.text(if (save) "Save" else "Open")
        isAcceptAllFileFilterUsed = !save
        fileFilter =
          if (extension == null)
            FileNameExtensionFilter(
              language.text("Clash save and editor projects"),
              "dat",
              "clashproj",
            )
          else
            FileNameExtensionFilter(
              language.text(
                if (extension == "dat") "Clash save slot (*.dat)"
                else "Clash editor project (*.clashproj)",
              ),
              extension,
            )
        if (filename != null) selectedFile = java.io.File(filename)
      }
    val choice = if (save) chooser.showSaveDialog(null) else chooser.showOpenDialog(null)
    if (choice == JFileChooser.APPROVE_OPTION) {
      val path = chooser.selectedFile.toPath().toAbsolutePath()
      result =
        if (save)
          chooseSaveTarget(path, requireNotNull(extension), language) { message ->
            javax.swing.JOptionPane.showConfirmDialog(
              chooser,
              message,
              language.text("Confirm replacement"),
              javax.swing.JOptionPane.OK_CANCEL_OPTION,
            ) == javax.swing.JOptionPane.OK_OPTION
          }
        else FileChoice(path)
    }
  }
  return result
}

internal fun chooseSaveTarget(
  selected: Path,
  extension: String,
  language: UiLanguage = UiLanguage.ENGLISH,
  confirmReplacement: (String) -> Boolean,
): FileChoice? {
  val filename =
    if (selected.toString().endsWith(".$extension", true)) selected
    else Path.of("$selected.$extension")
  val target = filename.toAbsolutePath().normalize()
  val slot = extension == "dat"
  val destinations = if (slot) listOf(target, SaveSlotIO.companionPath(target)) else listOf(target)
  val existing = destinations.filterTo(linkedSetOf()) { Files.exists(it) }
  val choice = FileChoice(target, existing)
  if (existing.isEmpty()) return choice

  val polish = language == UiLanguage.POLISH
  val names = existing.joinToString(if (polish) " i " else " and ") { it.fileName.toString() }
  val message =
    if (polish)
      "Nadpisać $names?" + if (slot) " Zachowamy kopie zapasowe istniejących plików." else ""
    else "Replace $names?" + if (slot) " Recovery backups of existing files will be kept." else ""
  return choice.takeIf { confirmReplacement(message) }
}
