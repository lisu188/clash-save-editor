package com.lis.clash.desktop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.text.TextLayoutResult
import com.lis.clash.SaveFormat
import com.lis.clash.editor.EditCommand
import com.lis.clash.editor.IssueSeverity
import com.lis.clash.editor.ProjectDraft
import com.lis.clash.editor.RecordId
import com.lis.clash.editor.RecordKind
import com.lis.clash.editor.SaveDocument
import com.lis.clash.editor.ValidationIssue
import com.lis.clash.editor.compareSaves
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * Renders the real workspace in a Skiko Compose scene, without opening or capturing native windows.
 * Set the test JVM property clash.preview.dir to retain PNG evidence of each viewport and theme.
 * Map fixtures use synthetic bytes and document commands. Only explicitly configured local checks
 * load game graphics. Keep those captures separate from the public test report.
 */
@OptIn(ExperimentalTestApi::class)
@Suppress("DEPRECATION")
@RunWith(Parameterized::class)
class WorkspaceLayoutTest(
  private val width: Int,
  private val height: Int,
  private val dark: Boolean,
) {
  @Test
  fun languageChoiceBeforeSetupAndInsideTheEditorPreservesUserNames() {
    runDesktopComposeUiTest(width = width, height = height) {
      val state = EditorState().apply { darkMode = dark }
      var language = "en"
      val actions = EditorActions({}, {}, {}, {}, {}, {}, rememberLanguage = { language = it })
      val setup = androidx.compose.runtime.mutableStateOf(true)
      setContent {
        if (setup.value) InstallerScreen(state, actions)
        else EditorWindow(state, actions, false, {}, {}, {})
      }
      onNodeWithText("Polski").performClick()
      assertActionVisible(onNodeWithText("Wybierz instalator…"))
      onNodeWithText("Otwórz zapis gry").assertDoesNotExist()
      savePreview("polish-installer", captureToImage())
      runOnIdle {
        assertEquals("pl", language)
        setup.value = false
      }
      assertActionVisible(onNodeWithText("Otwórz zapis gry"))
      assertActionVisible(onNodeWithText("Stwórz scenariusz od zera"))
      savePreview("polish-welcome", captureToImage())
      onNodeWithText("Utwórz z szablonu").performClick()
      onNodeWithText("Lustrzane odbicie").performClick()
      assertActionVisible(onNodeWithText("Utwórz mapę"))
      savePreview("polish-template", captureToImage())
      onNodeWithText("Anuluj").performClick()
      runOnIdle {
        state.install(SaveDocument.newScenario("Winter"))
      }
      onNodeWithText("Winter").assertIsDisplayed()
      onNodeWithText("Zima").assertDoesNotExist()
      onNodeWithText("Niezapisane zmiany").assertIsDisplayed()
      assertActionVisible(onNode(hasText("Zapisz projekt") and hasClickAction()))
      onNodeWithText("Ustaw graczy").assertIsDisplayed()
      onNodeWithText("Maluj").performClick()
      onNodeWithText("Maluj teren").performClick()
      onNodeWithText("Paleta").assertIsDisplayed()
      onNodeWithText("Pola").assertIsDisplayed()
      onNodeWithContentDescription("Mapa świata, 100 kolumn", substring = true).assertExists()
      savePreview("polish-map", captureToImage())
      onNodeWithText("Obiekty").performClick()
      onNodeWithText("Ustawienia graczy").assertIsDisplayed()
      runOnIdle { assertEquals("Winter", state.snapshot.name) }
    }
  }

  @Test
  fun languageChoiceInReportsAndTablesPreservesUserNames() {
    runDesktopComposeUiTest(width = width, height = height) {
      val state =
        EditorState().apply {
          darkMode = dark
          language = UiLanguage.POLISH
        }
      var language = "pl"
      val actions = EditorActions({}, {}, {}, {}, {}, {}, rememberLanguage = { language = it })
      setContent { EditorWindow(state, actions, false, {}, {}, {}) }
      val example =
        com.lis.clash.editor
          .ScenarioPlan(
            "Winter",
            com.lis.clash.editor.ScenarioTemplate.MIRRORED,
            100,
            100,
            listOf(
              com.lis.clash.editor.StartingSide("North"),
              com.lis.clash.editor.StartingSide("Summer"),
            ),
          )
          .create()
      runOnIdle {
        state.installTemplate(example, example.snapshot())
        state.openReport(false)
      }
      onNode(hasText("Summer") and hasText("Człowiek")).assertIsDisplayed()
      onNodeWithText("Lato").assertDoesNotExist()
      onNodeWithText("Jednostki w polu").assertIsDisplayed()
      savePreview("polish-balance", captureToImage())
      onNodeWithText("Gotowe").performClick()
      runOnIdle { state.page = WorkspacePage.ARMIES }
      onNodeWithText("+ Dodaj armię").assertIsDisplayed()
      onNodeWithText("Armia 0").assertIsDisplayed()
      onNodeWithText("Army 0").assertDoesNotExist()
      savePreview("polish-armies", captureToImage())
      onNodeWithText("Widok").performClick()
      onNodeWithText("English").performClick()
      onNode(hasText("Save project") and hasClickAction()).assertIsDisplayed()
      runOnIdle {
        assertEquals("en", language)
        assertEquals("Winter", state.snapshot.name)
      }
    }
  }

  @Test
  fun recoverDraftFromFileMenuOrLeaveItForLater() {
    runDesktopComposeUiTest(width = width, height = height) {
      val state = EditorState(SaveDocument.newScenario("Workshop")).apply { darkMode = dark }
      val entry =
        ProjectDraft.Entry(
          java.util.UUID.randomUUID(),
          java.time.Instant.parse("2026-01-21T12:15:00Z"),
          "Winter passage",
        )
      var restored: java.util.UUID? = null
      val actions =
        EditorActions(
          {},
          {},
          {},
          {},
          {},
          {},
          browseDrafts = { state.drafts = listOf(entry) },
          restoreDraft = { restored = it },
        )
      setContent { EditorWindow(state, actions, false, {}, {}, {}) }
      onNodeWithText("File").performClick()
      onNodeWithText("Recover drafts…").performClick()
      onNodeWithText("Winter passage").assertIsDisplayed()
      assertActionVisible(onNodeWithText("Recover"))
      savePreview("draft-recovery", captureToImage())
      onNodeWithText("Later").performClick()
      runOnIdle {
        assertEquals(null, restored)
        state.drafts = listOf(entry)
      }
      onNodeWithText("Recover").performClick()
      runOnIdle {
        assertEquals(entry.id, restored)
        assertEquals(null, state.drafts)
      }
    }
  }

  @Test
  fun installerScreenOnlyAcceptsAnExplicitFileAndNeverOpensTheEditor() {
    runDesktopComposeUiTest(width = width, height = height) {
      val state = EditorState()
      var attempts = 0
      var path: Path? = null
      val actions =
        EditorActions(
          {},
          {},
          {},
          {},
          {},
          {},
          loadArtwork = { pick, _ ->
            attempts++
            path = pick
            if (pick != null) state.setupError = GogGraphics.INVALID
          },
        )
      setContent { InstallerScreen(state, actions) }
      assertActionVisible(onNodeWithText("Choose installer…"))
      onNodeWithText("Open existing save").assertDoesNotExist()
      onNodeWithText("Create scenario from scratch").assertDoesNotExist()
      savePreview("installer", captureToImage())
      onNodeWithText("Choose installer…").performClick()
      runOnIdle {
        assertEquals(1, attempts)
        assertEquals(null, path)
        assertFalse(state.hasInstaller)
      }
      onNodeWithText("Remember this file on this computer").performClick()
      onNodeWithText("Enter a path").performClick()
      onNodeWithText("Use this file").assertIsNotEnabled()
      onNode(hasSetTextAction()).performTextInput("other.exe")
      onNodeWithText("Use this file").performClick()
      onNodeWithText(GogGraphics.INVALID).assertExists()
      runOnIdle {
        assertEquals(Path.of("other.exe"), path)
        assertFalse(state.hasInstaller)
        assertFalse(state.rememberInstaller)
      }
    }
  }

  @Test
  fun welcomeMapPlayersAndDialogKeepTheirActionsVisible() =
    runDesktopComposeUiTest(width = width, height = height) {
      val state = EditorState().apply { darkMode = dark }
      var requestedOpen = false
      var requestedSave = false
      var requestedExport = false
      val actions =
        EditorActions(
          newDocument = { state.install(SaveDocument.newScenario()) },
          open = { requestedOpen = true },
          openRecent = {},
          saveProject = { requestedSave = true },
          export = { requestedExport = true },
          close = {},
        )
      setContent { EditorWindow(state, actions, false, {}, {}, {}) }

      assertActionVisible(onNodeWithText("Create scenario from scratch"))
      assertActionVisible(onNodeWithText("Open existing save"))
      savePreview("welcome", captureToImage())
      onNodeWithText("Open existing save").performClick()
      runOnIdle {
        assertTrue(requestedOpen)
        assertFalse(state.hasDocument)
      }
      onNodeWithText("Create scenario from scratch").performClick()
      runOnIdle { assertTrue(state.hasDocument) }

      val fixture = previewDocument()
      runOnIdle {
        state.installTemplate(fixture, fixture.snapshot())
        state.select(RecordId(RecordKind.ARMY, 0))
      }
      assertActionVisible(onNode(hasText("Save project") and hasClickAction()))
      assertActionVisible(onNodeWithText("Export save"))
      assertActionVisible(onNodeWithText("Move"))
      assertActionVisible(onNodeWithText("Locate"))
      onNodeWithContentDescription("World map, 100 columns and 100 rows.", substring = true)
        .assertIsDisplayed()
      savePreview("map-selected", captureToImage())
      runOnIdle {
        state.tool = MapTool.TERRAIN
        state.paintValue = "4"
      }
      assertActionVisible(onNodeWithContentDescription("Brush mode"))
      assertActionVisible(onNodeWithContentDescription("Tile ID"))
      savePreview("brush", captureToImage())
      runOnIdle { state.tool = MapTool.SELECT }
      onNode(hasText("Save project") and hasClickAction()).performClick()
      onNodeWithText("Export save").performClick()
      runOnIdle {
        assertTrue(requestedSave)
        assertTrue(requestedExport)
        assertEquals(RecordId(RecordKind.ARMY, 0), state.selection)
      }

      onNodeWithText("Players").performClick()
      onNodeWithText("Players & starting setup").assertIsDisplayed()
      assertActionVisible(onAllNodesWithText("Configure").onFirst())
      savePreview("players", captureToImage())
      onAllNodesWithText("Configure").onFirst().performClick()
      onNodeWithText("Configure player 0").assertIsDisplayed()
      assertActionVisible(onNodeWithText("Apply"))
      assertActionVisible(onNodeWithText("Cancel"))
      savePreview("player-dialog", captureToImage())
      onNodeWithText("Cancel").performClick()
      onNodeWithText("Configure player 0").assertDoesNotExist()
    }

  @Test
  fun optionalLocalArtworkRendersAtBothMapScales() {
    org.junit.Assume.assumeTrue(
      "Requires a local Clash GOG installer",
      System.getProperty("clash.gog.installer") != null,
    )
    val installer = Path.of(System.getProperty("clash.gog.installer"))
    runDesktopComposeUiTest(width = width, height = height) {
      val state =
        EditorState().apply {
          darkMode = dark
          artwork = ClashArtwork.load(installer)
          showMinimap = true
        }
      val actions =
        EditorActions(
          {},
          {},
          {},
          {},
          {},
          {},
          toggleArtwork = { state.artworkVisible = !state.artworkVisible },
        )
      setContent { EditorWindow(state, actions, false, {}, {}, {}) }
      assertActionVisible(onNodeWithText("Open existing save"))
      savePreview("clash-welcome", captureToImage())
      assertActionVisible(onNodeWithText("New from template"))
      onNodeWithText("New from template").performClick()
      onNodeWithText("Mirror match").performClick()
      assertActionVisible(onNodeWithText("Create map"))
      savePreview("clash-template", captureToImage())
      onNodeWithText("Cancel").performClick()
      runOnIdle { assertFalse(state.hasDocument) }
      // Imported terrain variation is only for the local art preview. Editing still follows
      // TileEditingPolicy.
      val draft = SaveDocument.newScenario("The River Gate")
      val data = draft.datBytes()
      for (row in 0..99) for (col in 0..99) {
        val n = (row * 67 + col * 13 + row * col) % 17
        val forest = (row - 19) * (row - 19) + (col - 22) * (col - 22) > 24 + n / 2
        val terrain =
          when {
            col == 23 ||
              row == 20 ||
              (row in 18..19 && col in 19..20) ||
              (row in 21..22 && col in 25..26) ||
              (row == 21 && col == 22) ||
              (row == 23 && col == 20) -> 0
            forest && n > 3 -> 80
            forest && n > 0 -> 1
            n <= 1 -> 1
            n == 2 && (row + col) % 2 == 0 -> 3
            else -> 0
          }
        data[
          SaveFormat.TILE_RECORDS_FILE_OFFSET + (col * 100 + row) * SaveFormat.TILE_RECORD_SIZE] =
          terrain.toByte()
      }
      val doc = SaveDocument.fromDat(data, draft.facBytes())
      doc.execute(EditCommand.ConfigurePlayer(0, true, true, name = "North"))
      doc.execute(EditCommand.ConfigurePlayer(1, true, true, name = "South"))
      val army = doc.execute(EditCommand.CreateArmy(21, 22, 0, 1))!!
      doc.execute(EditCommand.AddUnit(army, 9))
      doc.execute(EditCommand.AddUnit(army, 5))
      doc.execute(EditCommand.CreateBuilding(18, 19, 0, 2, "Ironhold"))
      doc.execute(EditCommand.CreateBuilding(21, 25, 1, 1, "Outpost"))
      doc.execute(EditCommand.CreateArmy(20, 25, 1, 7))
      doc.execute(EditCommand.PaintTiles((0..99).map { it * 100 + 20 }, road = 867))
      doc.execute(EditCommand.PaintTiles((21..40).map { 2300 + it }, road = 866))
      doc.execute(EditCommand.PaintTiles(listOf(2320), road = 869))
      doc.execute(EditCommand.PaintTiles(listOf(2023), overlay = 728))
      doc.execute(EditCommand.PaintTiles(listOf(2422), terrain = 752))
      runOnIdle {
        state.installTemplate(doc, doc.snapshot())
        state.select(army)
      }
      onNodeWithText("100%").assertExists()
      savePreview("clash-map", captureToImage())
      onNodeWithContentDescription("Tool palette").performClick()
      onNodeWithContentDescription("Grassland · 0").performClick()
      assertActionVisible(onNodeWithContentDescription("Brush size 5"))
      savePreview("clash-palette", captureToImage())
      onNodeWithContentDescription("Sand · 4").performClick()
      onNodeWithContentDescription("Round brush").performClick()
      onNodeWithContentDescription("Brush size 5").performClick()
      onNodeWithContentDescription("World map, 100 columns", substring = true).performMouseInput {
        moveTo(center)
      }
      onNodeWithText("21 tiles", substring = true).assertExists()
      savePreview("clash-brush", captureToImage())
      onNodeWithContentDescription("Object palette").performClick()
      assertActionVisible(onNodeWithContentDescription("Place Castle · 2"))
      onNodeWithContentDescription("Place Castle · 2").performClick()
      val canvas = onNodeWithContentDescription("World map, 100 columns", substring = true)
      canvas.performMouseInput { moveTo(center + androidx.compose.ui.geometry.Offset(-64f, -64f)) }
      savePreview("clash-invalid", captureToImage())
      onNodeWithText("Target footprint is occupied").assertExists()
      canvas.performMouseInput { moveTo(center + androidx.compose.ui.geometry.Offset(0f, -128f)) }
      onNodeWithText("Place Castle · North · Esc to finish").assertExists()
      savePreview("clash-objects", captureToImage())
      val oldWidth = state.camera.size.value.width
      onNodeWithContentDescription("Single right sidebar").performClick()
      onNodeWithContentDescription("Place for player 1 · South").performClick()
      runOnIdle {
        assertEquals(1, state.stamp?.owner)
        assertTrue(state.camera.size.value.width > oldWidth)
      }
      assertActionVisible(onNodeWithContentDescription("Place Castle · 2"))
      canvas.performMouseInput { moveTo(center + androidx.compose.ui.geometry.Offset(0f, -128f)) }
      onNodeWithText("Place Castle · South · Esc to finish").assertExists()
      savePreview("clash-single-dock", captureToImage())
      onNodeWithContentDescription("Select and pan").performClick()
      onNodeWithContentDescription("Show placement limits").performClick()
      onNodeWithContentDescription("Find on map").performClick()
      onNode(hasSetTextAction() and hasContentDescription("Find on map")).performTextInput("South")
      onNodeWithText("2 matches").assertExists()
      savePreview("clash-find", captureToImage())
      onNodeWithContentDescription("Close search").performClick()
      onNodeWithContentDescription("Hide placement limits").performClick()
      onNodeWithContentDescription("Restore left sidebar").performClick()
      onNodeWithContentDescription("Select and pan").performClick()
      onNodeWithContentDescription("Fit map to window").performClick()
      savePreview("clash-overview", captureToImage())
      onNodeWithContentDescription("Game artwork").performClick()
      onNodeWithText("Use Clash artwork").performClick()
      onNodeWithContentDescription("Original tile size").assertDoesNotExist()
      runOnIdle { assertFalse(state.artworkVisible) }
    }
  }

  @Test
  fun scenarioReportComparesAllFivePlayersAndNavigatesWithoutEditing() =
    runDesktopComposeUiTest(width = width, height = height) {
      val doc = previewDocument()
      val revision = doc.revision
      val state = EditorState(doc).apply { darkMode = dark }
      setContent { EditorWindow(state, EditorActions({}, {}, {}, {}, {}, {}), false, {}, {}, {}) }
      onNodeWithText("Tools").performClick()
      onNodeWithText("Scenario balance").performClick()
      onNodeWithText("Field units").assertIsDisplayed()
      onNodeWithText("Greenvale").assertIsDisplayed()
      savePreview("balance", captureToImage())
      onNodeWithText("Save integrity").performClick()
      onNodeWithText("FILE STRUCTURE").performScrollTo().assertIsDisplayed()
      savePreview("integrity", captureToImage())
      onNodeWithText("Scenario balance").performClick()
      onNodeWithText("Greenvale").performClick()
      runOnIdle {
        assertEquals(RecordId(RecordKind.PLAYER, 4), state.selection)
        assertEquals(null, state.report)
        assertEquals(revision, doc.revision)
      }
    }

  @Test
  fun smallerDraftNeedsAnExplicitChoiceBeforeExportAndExpansionCanBeUndone() =
    runDesktopComposeUiTest(width = width, height = height) {
      val doc =
        com.lis.clash.editor
          .ScenarioPlan(
            "River crossing",
            com.lis.clash.editor.ScenarioTemplate.MIRRORED,
            24,
            40,
            listOf(
              com.lis.clash.editor.StartingSide("North"),
              com.lis.clash.editor.StartingSide("South"),
            ),
          )
          .create()
      val before = doc.datBytes()
      val state = EditorState(doc).apply { darkMode = dark }
      var accepted = 0
      fun review() {
        state.review =
          ComparisonReview(
            compareSaves(requireNotNull(state.exportBaseline), doc),
            "Draft",
            doc.revision,
            true,
            state.runExportChecks(),
          )
      }
      val actions = EditorActions({}, {}, {}, {}, { review() }, {}, confirmExport = { accepted++ })
      setContent { EditorWindow(state, actions, false, {}, {}, {}) }
      onNodeWithText("Export save").performClick()
      onNodeWithText("Choose export location…").assertIsNotEnabled()
      assertActionVisible(onNodeWithText("Expand to 100 × 100 and review"))
      savePreview("custom-map-review", captureToImage())
      onNodeWithText("Keep this size", substring = true).performClick()
      onNodeWithText("Choose export location…").assertIsEnabled()
      onNodeWithText("Cancel").performClick()
      onNodeWithText("Export save").performClick()
      onNodeWithText("Choose export location…").assertIsNotEnabled()
      onNodeWithText("Expand to 100 × 100 and review").performClick()
      onNodeWithText("Keep this size", substring = true).assertDoesNotExist()
      onNodeWithText("Choose export location…").assertIsEnabled()
      runOnIdle {
        assertEquals(0, accepted)
        assertEquals(100, state.snapshot.mapWidth)
        assertEquals(100, state.snapshot.mapHeight)
        assertEquals(doc.revision, state.review?.revision)
      }
      onNodeWithText("Cancel").performClick()
      runOnIdle {
        state.undo()
        assertTrue(before.contentEquals(doc.datBytes()))
      }
    }

  @Test
  fun reviewProtectsExportAndLocatesAChangedRecord() =
    runDesktopComposeUiTest(width = width, height = height) {
      val doc = previewDocument()
      val state = EditorState(doc).apply { darkMode = dark }
      val army = RecordId(RecordKind.ARMY, 0)
      state.execute(EditCommand.Move(army, 41, 21))
      state.execute(EditCommand.AdjustUnits(army, morale = 14))
      state.execute(EditCommand.PaintTiles(listOf(1133, 1134), terrain = 4))
      val delta = compareSaves(requireNotNull(state.exportBaseline), doc)
      val review = ComparisonReview(delta, "Previous.clashproj", doc.revision, true)
      var accepted = 0
      val actions =
        EditorActions({}, {}, {}, {}, { state.review = review }, {}, confirmExport = { accepted++ })
      setContent { EditorWindow(state, actions, false, {}, {}, {}) }
      onNodeWithText("Export save").performClick()
      onNodeWithText("Review export").assertIsDisplayed()
      assertActionVisible(onNodeWithText("Choose export location…"))
      savePreview("review", captureToImage())
      onNodeWithText("Cancel").performClick()
      runOnIdle {
        assertEquals(0, accepted)
        state.review =
          review.copy(issues = listOf(ValidationIssue(IssueSeverity.ERROR, "Blocked", army)))
      }
      onNodeWithText("Choose export location…").assertIsNotEnabled()
      onNodeWithContentDescription("Inspect Army #0").performClick()
      runOnIdle {
        assertEquals(null, state.review)
        assertEquals(army, state.mapFocusRequest)
        assertEquals(0, accepted)
      }
      onNodeWithText("Export save").performClick()
      onNodeWithText("Choose export location…").performClick()
      runOnIdle {
        assertEquals(1, accepted)
        assertEquals(null, state.review)
      }
    }

  @Test
  fun explicitInspectorToggleWorksWithoutASelection() =
    runDesktopComposeUiTest(width = width, height = height) {
      val state = EditorState(SaveDocument.newScenario()).apply { darkMode = dark }
      val actions = EditorActions({}, {}, {}, {}, {}, {})
      setContent { EditorWindow(state, actions, false, {}, {}, {}) }
      runOnIdle { assertEquals(null, state.selection) }

      if (width < 1180) {
        onNodeWithText("Build your scenario").assertDoesNotExist()
        onNodeWithContentDescription("Show inspector").performClick()
      }
      onNodeWithText("Build your scenario").assertIsDisplayed()
      assertActionVisible(onNodeWithContentDescription("Hide inspector"))
      onNodeWithContentDescription("Hide inspector").performClick()
      onNodeWithText("Build your scenario").assertDoesNotExist()
      assertActionVisible(onNodeWithContentDescription("Show inspector"))
      onNodeWithContentDescription("Show inspector").performClick()
      onNodeWithText("Build your scenario").assertIsDisplayed()
      assertActionVisible(onNode(hasText("Save project") and hasClickAction()))
      assertActionVisible(onNodeWithText("Export save"))
      runOnIdle { assertEquals(null, state.selection) }
      savePreview("draft-inspector", captureToImage())
    }

  @Test
  fun randomMapPreviewsUseTheSameSeedInBothTargets() {
    val installer = System.getProperty("clash.gog.installer")
    val prefix = if (installer != null) "clash-" else ""
    val previewLanguage = if (dark) UiLanguage.POLISH else UiLanguage.ENGLISH
    fun t(key: String) = previewLanguage.text(key)
    runDesktopComposeUiTest(width = width, height = height) {
      val state =
        EditorState().apply {
          darkMode = dark
          language = previewLanguage
          lastRandomMap =
            RandomSettings(
              com.lis.clash.editor.rmg.RandomMapPlan(
                20261230,
                players = 3,
                climate = com.lis.clash.editor.rmg.Climate.WOODED,
                wardens = com.lis.clash.editor.rmg.Wardens.MONSTERS,
              ),
            )
          if (installer != null) artwork = ClashArtwork.load(Path.of(installer))
        }
      val actions = EditorActions({}, {}, {}, {}, {}, {})
      setContent { EditorWindow(state, actions, false, {}, {}, {}) }
      fun awaitMap(side: Int) {
        val label = "${t("Map preview")} · $side × $side · ${t("Seed")} 20261230"
        waitUntil(timeoutMillis = 45000) {
          onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithContentDescription(label).assertIsDisplayed()
      }
      assertActionVisible(onNodeWithText(t("Random map")))
      onNodeWithText(t("Random map")).performClick()
      awaitMap(100)
      assertActionVisible(onNodeWithText(t("Open in editor")))
      assertActionVisible(onNodeWithText(t("Roll again")))
      savePreview(prefix + "rmg-classic", captureToImage())
      onNodeWithText(t("Zones")).performClick()
      assertFullText(onNodeWithText(t("Point to a zone to count its treasures and sites.")))
      savePreview(prefix + "rmg-zones", captureToImage())
      val classic = runOnIdle { checkNotNull(state.lastRandomMap).plan }.generate()
      val site =
        classic.map.sites.first { classic.zones[classic.zoneAt(it.index(100))].player == 0 }
      val zones =
        onNodeWithContentDescription("${t("Map preview")} · 100 × 100 · ${t("Seed")} 20261230")
      val scale = zones.fetchSemanticsNode().boundsInRoot.width / 100f
      zones.performMouseInput { moveTo(Offset(site.column + .5f, site.row + .5f) * scale) }
      assertFullText(
        onNodeWithText(
          "Red · ${t("Treasures")} 3 / 47 · ${t("Temples")} 1 · ${t("Foundations")} 1",
        ),
      )
      savePreview(prefix + "rmg-region", captureToImage())
      zones.performMouseInput { exit() }
      onNodeWithText(t("Clash HD · 200 × 200")).performClick()
      awaitMap(200)
      assertActionVisible(onNodeWithText(t("Copy seed")))
      assertActionVisible(onNodeWithText(t("Export HD files…")))
      onNodeWithText(t("Open in editor")).assertDoesNotExist()
      savePreview(prefix + "rmg-hd", captureToImage())
      onNodeWithText(t("Objects")).performClick()
      onNodeWithContentDescription(t("Zoom in")).performClick()
      savePreview(prefix + "rmg-hd-objects", captureToImage())
      assertActionVisible(onNodeWithContentDescription(t("Next starting castle")))
      onNodeWithContentDescription(t("Next starting castle")).performClick()
      onNodeWithText(t("Terrain")).performClick()
      savePreview(prefix + "rmg-hd-start", captureToImage())
      val hd =
        onNodeWithContentDescription("${t("Map preview")} · 200 × 200 · ${t("Seed")} 20261230")
      val bounds = hd.fetchSemanticsNode().boundsInRoot
      // The HD start has an eight-unit group to the north-east of its 2 × 2 castle.
      val cell = bounds.width * 16f / 200f
      hd.performMouseInput { moveTo(center + Offset(1.5f * cell, -1.5f * cell)) }
      savePreview(prefix + "rmg-hd-army", captureToImage())
      val highlander = previewLanguage.unit(16)
      assertFullText(onNodeWithText(highlander, substring = true))
      onNodeWithText("2 × $highlander, 6 × ${previewLanguage.unit(1)}", substring = true)
        .assertIsDisplayed()
      assertEquals(bounds, hd.fetchSemanticsNode().boundsInRoot)
      hd.performMouseInput { moveTo(center) }
      val garrison = "${t("Garrison")} · ${previewLanguage.unit(17)}, ${previewLanguage.unit(0)}"
      assertFullText(onNodeWithText(garrison, substring = true))
      hd.performMouseInput { exit() }
      onNodeWithText(garrison, substring = true).assertIsDisplayed()
      onNodeWithContentDescription(t("Fit map")).performClick()
      assertFullText(
        onNodeWithText(t("Click to zoom · Drag to pan · Double-click to fit"), substring = true),
      )
      onNodeWithText(t("Classic · 100 × 100")).performClick()
      awaitMap(100)
      onNodeWithText(t("River duel")).performClick()
      awaitMap(100)
      assertActionVisible(onNodeWithText(t("Open in editor")))
      savePreview(prefix + "rmg-duel", captureToImage())
      onNodeWithContentDescription(t("Next starting castle")).performClick()
      savePreview(prefix + "rmg-duel-start", captureToImage())
      onNodeWithText(t("Open in editor")).performClick()
      waitUntil(timeoutMillis = 45000) { state.hasDocument && !state.busy }
      runOnIdle {
        assertTrue(state.document.validate(true).isEmpty())
        assertEquals(2, state.snapshot.players.count { it.active })
        assertEquals(6, state.snapshot.tiles.count { it.road in 877..882 })
        assertTrue(state.document.dirty)
      }
      savePreview(prefix + "rmg-editor", captureToImage())
    }
  }

  private fun assertActionVisible(node: SemanticsNodeInteraction) {
    node.assertIsDisplayed().assertIsEnabled().assertHasClickAction()
    // assertIsDisplayed alone permits partial clipping. These un-clipped root bounds also
    // require every action to fit wholly inside the explicit test viewport at density 1.
    val bounds = node.getUnclippedBoundsInRoot()
    assertTrue(
      bounds.left.value >= -0.5f && bounds.top.value >= -0.5f,
      "Action begins outside $width x $height: $bounds",
    )
    assertTrue(
      bounds.right.value <= width + 0.5f && bounds.bottom.value <= height + 0.5f,
      "Action extends outside $width x $height: $bounds",
    )
  }

  private fun assertFullText(node: SemanticsNodeInteraction) {
    val results = mutableListOf<TextLayoutResult>()
    node.assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
      it(results)
    }
    val layout = results.single()
    assertTrue(
      !layout.hasVisualOverflow && (0 until layout.lineCount).none(layout::isLineEllipsized),
      "Truncated at $width × $height: ${layout.layoutInput.text} " +
        "(bounds ${layout.size}, right ${layout.getLineRight(0)}, bottom ${layout.getLineBottom(0)}, " +
        "width ${layout.didOverflowWidth}, height ${layout.didOverflowHeight}, ellipsis ${layout.isLineEllipsized(0)})",
    )
  }

  private fun savePreview(screen: String, bitmap: ImageBitmap) {
    assertEquals(width, bitmap.width, "The screenshot must match the requested offscreen viewport")
    assertEquals(
      height,
      bitmap.height,
      "The screenshot must match the requested offscreen viewport",
    )
    val destination = System.getProperty("clash.preview.dir")?.takeIf { it.isNotBlank() } ?: return
    if (
      screen.startsWith("clash-") &&
        Path.of(destination).normalize().fileName.toString() != "clash-ui"
    )
      return
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.readPixels(pixels)
    val image = BufferedImage(bitmap.width, bitmap.height, BufferedImage.TYPE_INT_ARGB)
    image.setRGB(0, 0, bitmap.width, bitmap.height, pixels, 0, bitmap.width)
    val directory = Path.of(destination).toAbsolutePath()
    Files.createDirectories(directory)
    val target = directory.resolve("$screen-${width}x$height-${if (dark) "dark" else "light"}.png")
    check(ImageIO.write(image, "png", target.toFile())) { "No PNG writer was available" }
  }

  companion object {
    @JvmStatic
    @Parameterized.Parameters(name = "{0}x{1}, dark={2}")
    fun viewports(): List<Array<Any>> =
      listOf(
        arrayOf(980, 700, false),
        arrayOf(980, 700, true),
        arrayOf(1440, 960, false),
        arrayOf(1440, 960, true),
      )

    private fun previewDocument(): SaveDocument {
      val blank = SaveDocument.newScenario("Verdant March")
      val importedBytes = blank.datBytes()
      // A meandering river with sand banks gives both renderers a visible change of terrain.
      val river = mutableListOf<Int>()
      val banks = mutableListOf<Int>()
      for (row in 0..99) {
        val center = 51 + (sin(row / 12.0) * 5 + sin(row / 4.0) * 1.6).toInt()
        val radius = 1 + (7 - kotlin.math.abs(64 - row)).coerceAtLeast(0) / 2
        val beach = 1 + (1.5 + 1.5 * sin(row / 7.0)).toInt()
        for (col in center - radius - beach..center + radius + beach) {
          val slot = com.lis.clash.toIndex(row, col)
          if (kotlin.math.abs(center - col) <= radius) river += slot else banks += slot
        }
      }
      // Exercise rendering of imported water. Creating water through brushes is deliberately
      // unsupported; this synthetic DAT fixture does not bypass that production policy.
      river.forEach { slot ->
        val offset = SaveFormat.TILE_RECORDS_FILE_OFFSET + slot * SaveFormat.TILE_RECORD_SIZE
        importedBytes[offset] = (603 and 255).toByte()
        importedBytes[offset + 1] = (603 ushr 8).toByte()
      }
      return SaveDocument.fromDat(importedBytes, blank.facBytes()).apply {
        val names = listOf("Copper", "Azure", "Northland", "Violet", "Greenvale")
        names.forEachIndexed { slot, name ->
          execute(EditCommand.ConfigurePlayer(slot, true, slot < 2, name = name))
        }
        execute(EditCommand.PaintTiles(banks, terrain = 4))
        val roads = linkedMapOf<Int, Int>()
        fun road(row: Int, col: Int, id: Int) {
          roads[com.lis.clash.toIndex(row, col)] = id
        }
        for (x in 12..31) road(29, x, 867)
        for (y in 30..64) road(y, 20, 866)
        road(29, 20, 869)
        for (x in 21..30) road(65, x, 867)
        road(65, 20, 874)
        for (x in 66..87) road(35, x, 867)
        for (y in 36..71) road(y, 76, 866)
        road(35, 76, 869)
        road(72, 76, 876)
        for (x in 72..75) road(72, x, 867)
        executeAll(
          roads.entries.groupBy({ it.value }, { it.key }).map { (id, cells) ->
            EditCommand.PaintTiles(cells, road = id)
          },
          "Lay roads",
        )
        execute(EditCommand.CreateArmy(22, 20, 0, 1))
        execute(EditCommand.CreateArmy(35, 70, 1, 2))
        execute(EditCommand.CreateArmy(65, 30, 2, 3))
        execute(EditCommand.CreateArmy(72, 72, 3, 4))
        execute(EditCommand.CreateArmy(45, 32, 4, 5))
        execute(EditCommand.CreateBuilding(28, 33, 0, 2, "Oakkeep"))
        execute(EditCommand.CreateBuilding(35, 64, 1, 2, "Azurekeep"))
        markSaved()
      }
    }
  }
}
