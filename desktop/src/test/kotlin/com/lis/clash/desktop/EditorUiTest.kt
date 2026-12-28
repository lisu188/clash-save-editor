package com.lis.clash.desktop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.lis.clash.SaveFormat
import com.lis.clash.UnitTypes
import com.lis.clash.editor.*
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test

/** Exercises rendered Compose controls and real document commands, without native file dialogs. */
class EditorUiTest {
  @get:Rule val compose = createComposeRule()
  private val actions = EditorActions({}, {}, {}, {}, {}, {})

  private fun show(state: EditorState) {
    compose.setContent { EditorWindow(state, actions, false, {}, {}, {}) }
  }

  @Test
  fun startupWaitsForChoiceBeforeCreatingDirtyScenario() {
    val state = EditorState()
    val startupActions = actions.copy(newDocument = { state.install(SaveDocument.newScenario()) })
    compose.setContent { EditorWindow(state, startupActions, false, {}, {}, {}) }
    compose.onNodeWithText("Create scenario from scratch").assertIsEnabled()
    compose.onNodeWithText("Open existing save").assertIsEnabled()
    compose.onNodeWithText("World canvas").assertDoesNotExist()
    compose.onNodeWithText("Save project").assertDoesNotExist()
    compose.runOnIdle {
      assertFalse(state.hasDocument)
      state.undo()
      state.redo()
    }
    compose.onNodeWithText("Create scenario from scratch").performClick()
    compose.onNodeWithText("Unofficial Clash Save Editor").assertDoesNotExist()
    compose.onNodeWithText("World canvas").assertExists()
    compose.runOnIdle {
      assertTrue(state.hasDocument)
      assertTrue(state.document.dirty)
      assertTrue(state.snapshot.entities.isEmpty())
    }
  }

  @Test
  fun cancelledOrFailedOpenKeepsStartupUntilSuccessfulLoad() {
    val state = EditorState()
    var attempts = 0
    val startupActions =
      actions.copy(
        open = {
          attempts++
          when (attempts) {
            1 -> Unit // Native chooser cancelled: no document is installed.
            2 -> state.error = "This save could not be read."
            else -> state.install(SaveDocument.newScenario().also { it.markSaved() })
          }
        },
      )
    compose.setContent { EditorWindow(state, startupActions, false, {}, {}, {}) }
    compose.onNodeWithText("Open existing save").performClick()
    compose.onNodeWithText("Unofficial Clash Save Editor").assertExists()
    compose.runOnIdle { assertFalse(state.hasDocument) }
    compose.onNodeWithText("Open existing save").performClick()
    compose.onNodeWithText("This save could not be read.").assertExists()
    compose.onNodeWithText("Understood").performClick()
    compose.onNodeWithText("Unofficial Clash Save Editor").assertExists()
    compose.runOnIdle { assertFalse(state.hasDocument) }
    compose.onNodeWithText("Open existing save").performClick()
    compose.onNodeWithText("World canvas").assertExists()
    compose.runOnIdle { assertFalse(state.document.dirty) }
  }

  @Test
  fun interruptedSaveCanBeRecoveredBeforeDocumentIsOpen() {
    val state = EditorState()
    val path = java.nio.file.Path.of("interrupted.dat")
    state.recoveryPath = path
    val startupActions =
      actions.copy(
        recover = {
          state.install(SaveDocument.newScenario().also { it.markSaved() })
        },
      )
    compose.setContent { EditorWindow(state, startupActions, false, {}, {}, {}) }
    compose.onNodeWithText("Recover interrupted game save").assertExists()
    compose.onNodeWithText("Cancel").performClick()
    compose.onNodeWithText("Unofficial Clash Save Editor").assertExists()
    compose.runOnIdle {
      assertFalse(state.hasDocument)
      state.recoveryPath = path
    }
    compose.onNodeWithText("Restore slot").performClick()
    compose.onNodeWithText("Recover interrupted game save").assertDoesNotExist()
    compose.onNodeWithText("World canvas").assertExists()
    compose.runOnIdle { assertTrue(state.hasDocument) }
  }

  @Test
  fun restoringAnEmptySlotShowsSuccessWithoutClosingAnExistingDocument() {
    val state = EditorState()
    val path = java.nio.file.Path.of("interrupted.dat")
    state.recoveryPath = path
    compose.setContent {
      EditorWindow(
        state,
        actions.copy(recover = { state.completeRecovery(path, null) }),
        false,
        {},
        {},
        {},
      )
    }
    compose.onNodeWithText("Restore slot").performClick()
    compose.onNodeWithText("This slot had no previous DAT to open", substring = true).assertExists()
    compose.runOnIdle {
      assertFalse(state.hasDocument)
      val current = SaveDocument.newScenario()
      state.install(current)
      state.recoveryPath = path
      state.completeRecovery(path, null)
      assertTrue(current === state.document)
      assertTrue(state.document.dirty)
      assertEquals(null, state.recoveryPath)
      assertEquals(null, state.error)
    }
  }

  @Test
  fun recentFileChoiceWaitsForSuccessfulInstall() {
    val preferences = java.util.prefs.Preferences.userNodeForPackage(EditorState::class.java)
    val previousRecent = preferences.get("recent", null)
    val path = java.nio.file.Path.of("recent-choice-ui-test.clashproj").toAbsolutePath()
    try {
      // Keep this test independent of the user's recent files and restore their list afterwards.
      preferences.put("recent", path.toString())
      val state = EditorState()
      var requestedPath: String? = null
      val startupActions = actions.copy(openRecent = { requestedPath = it })
      compose.setContent { EditorWindow(state, startupActions, false, {}, {}, {}) }
      compose.onNodeWithText(path.fileName.toString()).performClick()
      compose.onNodeWithText("Unofficial Clash Save Editor").assertExists()
      compose.runOnIdle {
        assertEquals(path.toString(), requestedPath)
        assertFalse(state.hasDocument)
        state.install(SaveDocument.newScenario().also { it.markSaved() }, source = path)
      }
      compose.onNodeWithText("Unofficial Clash Save Editor").assertDoesNotExist()
      compose.onNodeWithText("World canvas").assertExists()
      compose.runOnIdle {
        assertTrue(state.hasDocument)
        assertFalse(state.document.dirty)
      }
    } finally {
      if (previousRecent == null) preferences.remove("recent")
      else preferences.put("recent", previousRecent)
    }
  }

  @Test
  fun playerConfigurationDialogUpdatesDocument() {
    val state = EditorState(SaveDocument.newScenario())
    show(state)
    compose.onNodeWithText("Players").performClick()
    compose.onNodeWithText("Players & starting setup").assertExists()
    compose.onAllNodesWithText("Configure").onFirst().performClick()
    compose.onNodeWithText("Configure player 0").assertExists()
    compose.onNodeWithText("Name").performTextReplacement("Amber")
    compose.onNodeWithText("Apply").performClick()
    compose.runOnIdle { assertEquals("Amber", state.snapshot.players.first().name) }
  }

  @Test
  fun playerSwitchRowsAndNamedChoicesConfigureComputerPlayer() {
    val state = EditorState(SaveDocument.newScenario())
    show(state)
    compose.onNodeWithText("Players").performClick()
    compose.onAllNodesWithText("Configure").onFirst().performClick()
    compose.onNodeWithText("Name").performTextReplacement("Azure")
    compose.onNodeWithText("Active").assertIsOff().performClick().assertIsOn()
    compose.onNodeWithText("Human").assertIsOn().performClick().assertIsOff()
    compose.onNodeWithContentDescription("Intelligence: Easy").performScrollTo().performClick()
    compose.onNodeWithText("Hard").performClick()
    compose.onNodeWithContentDescription("Religion: Christian").performScrollTo().performClick()
    compose.onNodeWithText("Pagan").performClick()
    compose.onNodeWithText("Apply").performClick()
    compose.runOnIdle {
      val player = state.snapshot.players.first()
      assertEquals("Azure", player.name)
      assertTrue(player.active)
      assertFalse(player.human)
      assertEquals(2, player.intelligence)
      assertEquals(0, player.religion)
    }
  }

  @Test
  fun namedArmySelectorsUseActivePlayerAndUnitIds() {
    val document = SaveDocument.newScenario()
    document.execute(EditCommand.ConfigurePlayer(0, true, true, name = "Amber"))
    document.execute(EditCommand.ConfigurePlayer(1, true, true, name = "Azure"))
    document.execute(EditCommand.ConfigurePlayer(2, false, false, name = "Dormant"))
    val state = EditorState(document).also { it.page = WorkspacePage.ARMIES }
    show(state)
    compose.onNodeWithText("+ Add army").performClick()
    compose.onNodeWithContentDescription("Player: Amber · Player 0").performClick()
    compose.onNodeWithText("Dormant · Player 2").assertDoesNotExist()
    compose.onNodeWithText("Azure · Player 1").performClick()
    val firstUnitName = requireNotNull(UnitTypes.metadata(0)).displayName
    val chosenUnitName = requireNotNull(UnitTypes.metadata(1)).displayName
    compose.onNodeWithContentDescription("Unit type: $firstUnitName").performClick()
    compose.onNodeWithText(chosenUnitName).performClick()
    compose.onNodeWithText("Apply").performClick()
    compose.runOnIdle {
      val army = state.snapshot.entities.single()
      assertEquals(RecordId(RecordKind.ARMY, 0), army.id)
      assertEquals(1, army.owner)
      assertEquals(1, army.units.single().type)
    }
  }

  @Test
  fun createArmyAndUndoThroughRenderedControls() {
    val document = SaveDocument.newScenario()
    document.execute(EditCommand.ConfigurePlayer(0, true, true, name = "Amber"))
    val state = EditorState(document)
    state.page = WorkspacePage.ARMIES
    show(state)
    compose.onNodeWithText("+ Add army").performClick()
    compose.onNodeWithText("Create army").assertExists()
    compose.onNodeWithText("Apply").performClick()
    compose.runOnIdle {
      assertEquals(1, state.snapshot.entities.size)
      assertEquals(RecordId(RecordKind.ARMY, 0), state.selection)
    }
    compose.onNodeWithContentDescription("Undo").performClick()
    compose.runOnIdle { assertTrue(state.snapshot.entities.isEmpty()) }
  }

  @Test
  fun selectingFilteredSparseArmyKeepsPhysicalSlot() {
    val document = SaveDocument.newScenario()
    document.execute(EditCommand.ConfigurePlayer(0, true, true, name = "Amber"))
    val deleted = document.execute(EditCommand.CreateArmy(10, 10, 0))!!
    val surviving = document.execute(EditCommand.CreateArmy(12, 12, 0))!!
    document.execute(EditCommand.Delete(deleted))
    val state = EditorState(document)
    state.page = WorkspacePage.ARMIES
    state.query = "Army 1"
    show(state)
    compose.onNodeWithText("#1").performClick()
    compose.runOnIdle { assertEquals(surviving, state.selection) }
  }

  @Test
  fun clearFiltersRestoresRowsWithoutLosingPhysicalSelection() {
    val document = SaveDocument.newScenario()
    document.execute(EditCommand.ConfigurePlayer(0, true, true, name = "Amber"))
    document.execute(EditCommand.ConfigurePlayer(1, true, true, name = "Azure"))
    document.execute(EditCommand.CreateArmy(10, 10, 0))
    val selected = document.execute(EditCommand.CreateArmy(20, 20, 1))!!
    document.markSaved()
    val revision = document.revision
    val state =
      EditorState(document).also {
        it.page = WorkspacePage.ARMIES
        it.selection = selected
        it.ownerFilter = 0
        it.query = "no matching formation"
      }
    show(state)
    compose.onNodeWithText("No matching armies").assertExists()
    compose.onNodeWithText("Clear filters").performClick()
    compose.onNodeWithText("#0").assertExists()
    compose.onNodeWithText("#1").assertExists()
    compose.onNodeWithText("No matching armies").assertDoesNotExist()
    compose.runOnIdle {
      assertEquals("", state.query)
      assertEquals(null, state.ownerFilter)
      assertEquals(selected, state.selection)
      assertEquals(revision, document.revision)
      assertFalse(document.dirty)
    }
  }

  @Test
  fun dockedBrushPaletteHistoryAndPlacedObjectTreeFollowOneDocument() {
    val doc = SaveDocument.newScenario()
    doc.execute(EditCommand.ConfigurePlayer(0, true, true))
    doc.markSaved()
    val army = doc.execute(EditCommand.CreateArmy(43, 27, 0))!!
    val state = EditorState(doc)
    show(state)
    compose.onNodeWithContentDescription("Locate Army #0").performClick()
    compose.runOnIdle { assertEquals(army, state.selection) }
    compose.onNodeWithContentDescription("Tool palette").performClick()
    compose.onNodeWithContentDescription("Sand · 4").performClick()
    compose.onNodeWithContentDescription("Brush size 3").performClick()
    val canvas = compose.onNodeWithContentDescription("World map, 100 columns", substring = true)
    canvas.performTouchInput { click(center + Offset(80f, 20f)) }
    compose.runOnIdle {
      assertEquals(9, state.snapshot.tiles.count { it.terrain == 4 })
      assertEquals(MapPanel.TOOLS, state.mapPanel)
    }
    compose.onNodeWithText("History").performClick()
    compose.onNodeWithContentDescription("History step 1").performClick()
    compose.runOnIdle {
      assertTrue(state.snapshot.entities.isEmpty())
      assertFalse(doc.dirty)
    }
    compose.onNodeWithContentDescription("History step 3").performClick()
    compose.runOnIdle {
      assertEquals(army, state.snapshot.entities.single().id)
      assertEquals(9, state.snapshot.tiles.count { it.terrain == 4 })
    }
    compose.onNodeWithContentDescription("Hide rulers").performClick()
    compose.runOnIdle { assertFalse(state.showRulers) }
  }

  @Test
  fun findNavigatesByUnitNameAcrossOwnersAndWrapsBothWaysWithoutEditing() {
    val doc = SaveDocument.newScenario()
    doc.execute(EditCommand.ConfigurePlayer(0, true, true, name = "East"))
    doc.execute(EditCommand.ConfigurePlayer(1, true, false, name = "West"))
    val last = doc.execute(EditCommand.CreateArmy(80, 34, 0, 1))!!
    val first = doc.execute(EditCommand.CreateArmy(13, 11, 1, 1))!!
    val castle = doc.execute(EditCommand.CreateBuilding(30, 40, 0, name = "Home"))!!
    doc.markSaved()
    val state = EditorState(doc)
    state.ownerFilter = 0
    show(state)
    val map = compose.onNodeWithContentDescription("World map, 100 columns", substring = true)
    map.performTouchInput { click(center) }
    map.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.F) } }
    val search = compose.onNode(hasSetTextAction() and hasContentDescription("Find on map"))
    search.performTextInput("lekka piechota")
    search.performKeyInput { pressKey(Key.Enter) }
    compose.runOnIdle {
      assertEquals(first, state.selection)
      assertEquals(null, state.ownerFilter)
    }
    search.performKeyInput { pressKey(Key.F3) }
    compose.runOnIdle { assertEquals(last, state.selection) }
    search.performKeyInput { pressKey(Key.F3) }
    compose.runOnIdle { assertEquals(first, state.selection) }
    search.performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.F3) } }
    compose.runOnIdle { assertEquals(last, state.selection) }
    search.performTextReplacement("east castle 30,40")
    compose.onNodeWithContentDescription("Next match").performClick()
    compose.runOnIdle { assertEquals(castle, state.selection) }
    compose.onNodeWithContentDescription("Close search").performClick()
    map.performTouchInput { click(center) }
    map.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.P) } }
    compose.runOnIdle {
      assertTrue(state.placementLayer)
      assertFalse(doc.dirty)
    }
  }

  @Test
  fun singleSidebarPlacesForTheSelectedPlayerAndKeepsTheMinimapReachable() {
    val doc = SaveDocument.newScenario()
    for (i in 0..4) doc.execute(EditCommand.ConfigurePlayer(i, true, true, name = "Commander$i"))
    val state = EditorState(doc)
    show(state)
    compose.onNodeWithContentDescription("Single right sidebar").performClick()
    compose.onNodeWithContentDescription("Object palette").performClick()
    compose.onNodeWithContentDescription("Place Castle · 2").performClick()
    compose.onNodeWithContentDescription("Place for player 4 · Commander4").performClick()
    compose
      .onNodeWithContentDescription("World map, 100 columns", substring = true)
      .performTouchInput { click(center) }
    compose.runOnIdle { assertEquals(4, state.snapshot.entities.single().owner) }
    compose.onNodeWithContentDescription("Close inspector").performClick()
    compose.onNodeWithContentDescription("Show minimap").performClick()
    compose.onNodeWithContentDescription("Minimap · click or drag to navigate").assertIsDisplayed()
    compose.onNodeWithContentDescription("Restore left sidebar").performClick()
    compose.onNodeWithContentDescription("Locate Building #0").assertExists()
  }

  @Test
  fun roundBrushPaintsOnlyPreviewedCellsAndUndoRestoresTheWholeStroke() {
    val doc = SaveDocument.newScenario()
    doc.execute(EditCommand.ConfigurePlayer(0, true, true))
    doc.markSaved()
    val state = EditorState(doc)
    show(state)
    compose.onNodeWithContentDescription("Tool palette").performClick()
    compose.onNodeWithContentDescription("Sand · 4").performClick()
    compose.onNodeWithContentDescription("Round brush").performClick()
    val canvas = compose.onNodeWithContentDescription("World map, 100 columns", substring = true)
    canvas.performMouseInput { moveTo(center) }
    compose.onNodeWithText("1 tile  ·", substring = true).assertExists()
    compose.onNodeWithContentDescription("Brush size 5").performClick()
    canvas.performMouseInput { moveTo(center) }
    compose.onNodeWithText("21 tiles", substring = true).assertExists()
    canvas.performTouchInput { click(center) }
    compose.runOnIdle {
      assertEquals(21, state.snapshot.tiles.count { it.terrain == 4 })
      state.undo()
      assertFalse(doc.dirty)
    }
  }

  @Test
  fun stampPaletteChecksBlockedCornersAcceptsMultiplePlacementsAndEscapes() {
    val doc = SaveDocument.newScenario()
    doc.execute(EditCommand.ConfigurePlayer(0, true, true))
    doc.execute(EditCommand.CreateArmy(45, 45, 0))
    doc.markSaved()
    val state = EditorState(doc)
    show(state)
    compose.onNodeWithContentDescription("Object palette").performClick()
    compose.onNodeWithContentDescription("Place Castle · 2").performClick()
    val map = compose.onNodeWithContentDescription("World map, 100 columns", substring = true)
    val view = state.camera.view.value
    fun cell(y: Int, x: Int) =
      Offset(view.x + (x + .5f) * view.cellSize, view.y + (y + .5f) * view.cellSize)
    val revision = doc.revision
    map.performTouchInput { click(cell(44, 44)) }
    compose.runOnIdle {
      assertEquals(revision, doc.revision)
      assertFalse(doc.dirty)
      assertTrue(state.notice.contains("occupied"), state.notice)
    }
    map.performTouchInput { click(cell(35, 35)) }
    map.performTouchInput { click(cell(36, 52)) }
    compose.runOnIdle {
      assertEquals(2, state.snapshot.entities.count { it.id.kind == RecordKind.BUILDING })
      assertEquals(revision + 2, doc.revision)
      assertEquals(PlacementStamp(0, false, 2), state.stamp)
    }
    map.performKeyInput { pressKey(Key.Escape) }
    compose.runOnIdle { assertEquals(null, state.stamp) }
    map.performTouchInput { click(cell(36, 36)) }
    compose.runOnIdle { assertEquals(RecordId(RecordKind.BUILDING, 0), state.selection) }
    map.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.D) } }
    compose.onNodeWithText("Clone Building #0").assertExists()
    compose.onNodeWithText("Cancel").performClick()
    compose.runOnIdle { assertEquals(revision + 2, doc.revision) }
  }

  @Test
  fun rectangleCanBeCopiedWithKeysAndPastedRepeatedlyWithoutMovingOriginals() {
    val doc = SaveDocument.newScenario()
    doc.execute(EditCommand.ConfigurePlayer(0, true, true))
    doc.execute(EditCommand.CreateBuilding(39, 39, 0))
    doc.execute(EditCommand.CreateArmy(44, 44, 0))
    doc.execute(EditCommand.PaintTiles(listOf(4242), 4, road = 866))
    doc.markSaved()
    val original = doc.datBytes()
    val rev = doc.revision
    val state = EditorState(doc)
    show(state)
    val map = compose.onNodeWithContentDescription("World map, 100 columns", substring = true)
    fun cell(index: Int) =
      state.camera.view.value.let { v ->
        Offset(v.x + (index + .5f) * v.cellSize, v.y + (index + .5f) * v.cellSize)
      }
    compose.onNodeWithContentDescription("Copy region").assertIsNotEnabled()
    compose.onNodeWithContentDescription("Select rectangle").performClick()
    map.performTouchInput {
      down(cell(46))
      moveTo(cell(38))
      up()
    }
    compose.onNodeWithContentDescription("Copy region").assertIsEnabled()
    map.performKeyInput {
      withKeyDown(Key.CtrlLeft) {
        pressKey(Key.C)
        pressKey(Key.V)
      }
    }
    compose.runOnIdle {
      assertTrue(state.pasting)
      assertEquals(9, state.clipboard?.rows)
    }
    map.performMouseInput { moveTo(cell(39)) }
    compose.waitUntil(5000) {
      compose
        .onAllNodesWithText("Paste area is occupied", substring = true)
        .fetchSemanticsNodes()
        .isNotEmpty()
    }
    map.performTouchInput { click(cell(39)) }
    compose.runOnIdle {
      assertEquals(rev, doc.revision)
      assertFalse(doc.dirty)
    }
    map.performTouchInput { click(cell(52)) }
    map.performTouchInput { click(cell(64)) }
    compose.runOnIdle {
      assertEquals(rev + 2, doc.revision)
      assertEquals(6, state.snapshot.entities.size)
      assertEquals(866, state.snapshot.tiles[5656].road)
      assertEquals(866, state.snapshot.tiles[6868].road)
      assertEquals(2, state.selectedIds.size)
    }
    map.performKeyInput { pressKey(Key.Escape) }
    compose.runOnIdle {
      assertFalse(state.pasting)
      state.undo()
      state.undo()
      assertContentEquals(original, doc.datBytes())
      state.install(SaveDocument.newScenario())
      assertEquals(null, state.clipboard)
    }
  }

  @Test
  fun groupDragRespectsCornerOffsetRejectsCollisionAndAppliesOneUndo() {
    val doc = SaveDocument.newScenario()
    doc.execute(EditCommand.ConfigurePlayer(0, true, true))
    doc.execute(EditCommand.ConfigurePlayer(1, true, false))
    val castle = doc.execute(EditCommand.CreateBuilding(39, 39, 0))!!
    val army = doc.execute(EditCommand.CreateArmy(44, 44, 0))!!
    doc.execute(EditCommand.CreateArmy(54, 54, 1))
    doc.markSaved()
    val original = doc.datBytes()
    val facts = doc.facBytes()
    val rev = doc.revision
    val state = EditorState(doc)
    show(state)
    val map = compose.onNodeWithContentDescription("World map, 100 columns", substring = true)
    // Opening the group inspector can change canvas bounds, so resolve each gesture against the
    // live camera.
    fun cell(row: Int, column: Int = row) =
      state.camera.view.value.let { view ->
        Offset(view.x + (column + .5f) * view.cellSize, view.y + (row + .5f) * view.cellSize)
      }
    compose.onNodeWithContentDescription("Select rectangle").performClick()
    map.performTouchInput {
      down(cell(46))
      moveTo(cell(40))
      up()
    }
    compose.runOnIdle {
      assertEquals(setOf(castle, army), state.selectedIds)
      assertEquals(7, state.region?.columns)
    }
    map.performTouchInput {
      down(cell(40))
      moveTo(cell(50))
      up()
    }
    compose.runOnIdle {
      assertEquals(rev, doc.revision)
      assertContentEquals(original, doc.datBytes())
      assertTrue(state.notice.contains("occupied"), state.notice)
    }
    map.performTouchInput {
      down(cell(40))
      moveTo(cell(60, 56))
    }
    compose.onNodeWithText("Move 2 · 60,56").assertExists()
    compose.runOnIdle { assertEquals(rev, doc.revision) }
    map.performTouchInput { up() }
    compose.runOnIdle {
      assertEquals(rev + 1, doc.revision)
      val movedCastle = state.snapshot.entities.single { it.id == castle }
      val movedArmy = state.snapshot.entities.single { it.id == army }
      assertEquals(59 to 55, movedCastle.row to movedCastle.column)
      assertEquals(64 to 60, movedArmy.row to movedArmy.column)
      assertEquals(setOf(castle, army), state.selectedIds)
      state.undo()
      assertContentEquals(original, doc.datBytes())
      assertContentEquals(facts, doc.facBytes())
    }
    compose.onNodeWithText("Morale").performTextReplacement("16")
    compose.onNodeWithText("Apply to selection").performScrollTo().performClick()
    compose.runOnIdle {
      assertEquals(16, state.snapshot.entities.single { it.id == army }.units.single().morale)
      state.undo()
      assertContentEquals(original, doc.datBytes())
    }
    compose
      .onNodeWithContentDescription("Delete selected formations")
      .performScrollTo()
      .performClick()
    compose.onNodeWithText("Delete group").performClick()
    compose.runOnIdle {
      assertEquals(1, state.snapshot.entities.size)
      state.undo()
      assertContentEquals(original, doc.datBytes())
      assertContentEquals(facts, doc.facBytes())
    }
  }

  @Test
  fun templateJourneyRejectsClippedCastlesThenExpandsAndSetsACompanionScheme() {
    val state = EditorState()
    show(state)
    compose.onNodeWithText("New from template").performScrollTo().performClick()
    compose.onNodeWithText("Four corners").performClick()
    compose.onNodeWithText("Columns").performTextReplacement("52")
    compose.onNodeWithText("Rows").performTextReplacement("39")
    compose.onNodeWithText("Create map").performClick()
    compose.waitUntil(15000) { state.hasDocument && !state.busy }
    compose.runOnIdle {
      assertEquals(52, state.snapshot.mapWidth)
      assertEquals(39, state.snapshot.mapHeight)
      assertEquals(8, state.snapshot.entities.size)
      assertEquals(4, state.snapshot.players.count { it.active })
    }
    compose.onNodeWithText("Tools").performClick()
    compose.onNodeWithText("Map size and turn…").performClick()
    compose.onNodeWithText("Rows").performTextReplacement("23")
    compose.onNodeWithText("Apply").performClick()
    compose.onNodeWithText("outside the map", substring = true).assertExists()
    compose.runOnIdle { assertEquals(39, state.snapshot.mapHeight) }
    compose.onNodeWithText("Rows").performTextReplacement("42")
    compose.onNodeWithText("Apply").performClick()
    compose.runOnIdle {
      assertEquals(42, state.snapshot.mapHeight)
      state.select(RecordId(RecordKind.BUILDING, 1))
    }
    compose.onNodeWithText("FAC scheme · None").performScrollTo().performClick()
    compose.onNodeWithText("Scheme 2").performClick()
    compose.runOnIdle {
      assertTrue("(schemat 1 1 2)" in state.document.facBytes()!!.toString(Charsets.ISO_8859_1))
      state.undo()
      assertFalse("schemat" in state.document.facBytes()!!.toString(Charsets.ISO_8859_1))
    }
  }

  @Test
  fun actualCanvasClickResolvesRectangularMapPhysicalTile() {
    val draft = SaveDocument.newScenario()
    draft.execute(EditCommand.ConfigurePlayer(0, true, true, name = "Amber"))
    val bytes = draft.datBytes()
    // On screen X is the outer axis of the physical tile table.
    bytes[SaveFormat.MAP_WIDTH_FILE_OFFSET] = 40
    bytes[SaveFormat.MAP_HEIGHT_FILE_OFFSET] = 20
    val state = EditorState(SaveDocument.fromDat(bytes, draft.facBytes()))
    show(state)
    val canvas =
      compose.onNodeWithContentDescription(
        "World map, 40 columns and 20 rows. Click to select a tile or entity. Drag to pan and scroll to zoom.",
      )
    val bounds = canvas.fetchSemanticsNode().boundsInRoot
    val viewport = MapViewport.fit(bounds.width, bounds.height, rows = 20, columns = 40)
    canvas.performTouchInput {
      click(Offset(viewport.x + 7.5f * viewport.cellSize, viewport.y + 2.5f * viewport.cellSize))
    }
    compose.runOnIdle { assertEquals(RecordId(RecordKind.TILE, 702), state.selection) }
  }

  @Test
  fun showOnMapCentersDistantArmyForActualCanvasSelection() {
    val document = SaveDocument.newScenario()
    document.execute(EditCommand.ConfigurePlayer(0, true, true, name = "Amber"))
    val army = document.execute(EditCommand.CreateArmy(80, 80, 0))!!
    val state = EditorState(document).also { it.page = WorkspacePage.ARMIES }
    show(state)
    compose.runOnIdle { state.showOnMap(army) }
    compose.onNodeWithText("World canvas").assertExists()
    compose.runOnIdle {
      assertTrue(state.inspectorOpen)
      // Clear the selection without another focus request so the click must resolve its target.
      state.selection = null
    }
    val canvas =
      compose.onNodeWithContentDescription(
        "World map, 100 columns and 100 rows. Click to select a tile or entity. Drag to pan and scroll to zoom.",
      )
    val bounds = canvas.fetchSemanticsNode().boundsInRoot
    canvas.performTouchInput { click(Offset(bounds.width / 2, bounds.height / 2)) }
    compose.runOnIdle { assertEquals(army, state.selection) }
  }

  @Test
  fun minimapCentersTheWorldAndSwitchesToForceClustersWithoutEditing() {
    val doc = SaveDocument.newScenario()
    doc.execute(EditCommand.ConfigurePlayer(0, true, true))
    val army = doc.execute(EditCommand.CreateArmy(75, 25, 0))!!
    doc.markSaved()
    val state = EditorState(doc).apply { showMinimap = false }
    show(state)
    compose.onNodeWithContentDescription("Show minimap").performClick()
    compose.onNodeWithContentDescription("Show army concentrations").performClick()
    compose.onNodeWithText("Forces").assertExists()
    val mini = compose.onNodeWithContentDescription("Minimap · click or drag to navigate")
    val bounds = mini.fetchSemanticsNode().boundsInRoot
    mini.performTouchInput { click(Offset(bounds.width * .255f, bounds.height * .755f)) }
    val world = compose.onNodeWithContentDescription("World map, 100 columns", substring = true)
    world.performTouchInput { click(center) }
    compose.runOnIdle {
      assertEquals(army, state.selection)
      assertFalse(doc.dirty)
    }
    compose.onNodeWithContentDescription("Close minimap").performClick()
    mini.assertDoesNotExist()
  }

  @Test
  fun brushMenuAndCanvasApplyOneRectangleThenSampleWithoutEditing() {
    val doc = SaveDocument.newScenario()
    val state =
      EditorState(doc).also {
        it.inspectorOpen = false
        it.tool = MapTool.TERRAIN
        it.paintValue = "4"
      }
    show(state)
    compose.onNodeWithContentDescription("Brush mode").performClick()
    compose.onNodeWithText("Rectangle").performClick()
    val canvas = compose.onNodeWithContentDescription("World map, 100 columns", substring = true)
    val bounds = canvas.fetchSemanticsNode().boundsInRoot
    val viewport = MapViewport.fit(bounds.width, bounds.height, 100, 100)
    fun cell(row: Int, col: Int) =
      Offset(
        viewport.x + (col + .5f) * viewport.cellSize,
        viewport.y + (row + .5f) * viewport.cellSize,
      )
    canvas.performTouchInput {
      down(cell(55, 56))
      moveTo(cell(47, 44))
    }
    compose.runOnIdle { assertEquals(0L, doc.revision) }
    canvas.performTouchInput { up() }
    compose.runOnIdle {
      assertEquals(1L, doc.revision)
      assertEquals(9 * 13, state.snapshot.tiles.count { it.terrain == 4 })
      state.paintValue = "0"
    }
    compose.onNodeWithContentDescription("Brush mode").performClick()
    compose.onNodeWithText("Eyedropper").performClick()
    canvas.performTouchInput { click(cell(50, 50)) }
    compose.runOnIdle {
      assertEquals("4", state.paintValue)
      assertEquals(BrushMode.DRAW, state.brushMode)
      assertEquals(1L, doc.revision)
      state.undo()
      assertFalse(state.snapshot.tiles.any { it.terrain == 4 })
    }
  }

  @Test
  fun sparseRoadDragPaintsEveryCrossedTileInOneUndoStep() {
    val document = SaveDocument.newScenario()
    document.execute(EditCommand.ConfigurePlayer(0, true, true, name = "Amber"))
    document.markSaved()
    val original = document.datBytes()
    val revision = document.revision
    val state =
      EditorState(document).also {
        it.inspectorOpen = false
        it.tool = MapTool.ROAD
        it.paintValue = "872"
      }
    show(state)
    val canvas =
      compose.onNodeWithContentDescription(
        "World map, 100 columns and 100 rows. Click to select a tile or entity. Drag to pan and scroll to zoom.",
      )
    val bounds = canvas.fetchSemanticsNode().boundsInRoot
    val viewport = MapViewport.fit(bounds.width, bounds.height, rows = 100, columns = 100)
    fun position(column: Int) =
      Offset(
        viewport.x + (column + .5f) * viewport.cellSize,
        viewport.y + 60.5f * viewport.cellSize,
      )
    canvas.performTouchInput {
      down(position(20))
      moveTo(position(40))
    }
    compose.runOnIdle { state.tool = MapTool.SELECT }
    canvas.performTouchInput { up() }
    compose.runOnIdle {
      assertEquals(revision, document.revision)
      assertContentEquals(original, document.datBytes())
      state.tool = MapTool.ROAD
    }
    canvas.performTouchInput {
      down(position(20))
      moveTo(position(40))
      moveTo(position(60))
      up()
    }
    compose.runOnIdle {
      assertEquals(revision + 1, document.revision)
      assertEquals(
        (20..60).map { it * 100 + 60 },
        state.snapshot.tiles.filter { it.road == 872 }.map { it.slot },
      )
      state.undo()
      assertContentEquals(original, document.datBytes())
      assertFalse(document.dirty)
    }
  }

  @Test
  fun trapBrushDefaultsToTheOnlyActivePlayer() {
    val document = SaveDocument.newScenario()
    document.execute(EditCommand.ConfigurePlayer(1, true, true, name = "Azure"))
    document.markSaved()
    val state = EditorState(document).also { it.inspectorOpen = false }
    show(state)
    compose.onNodeWithText("Paint").performClick()
    compose.onNodeWithText("Place traps").performClick()
    compose.onNodeWithContentDescription("Trap player: Azure").assertExists()
    compose.runOnIdle {
      assertEquals(MapTool.TRAP, state.tool)
      assertEquals("2", state.paintValue)
    }
    val canvas =
      compose.onNodeWithContentDescription(
        "World map, 100 columns and 100 rows. Click to select a tile or entity. Drag to pan and scroll to zoom.",
      )
    val bounds = canvas.fetchSemanticsNode().boundsInRoot
    val viewport = MapViewport.fit(bounds.width, bounds.height, rows = 100, columns = 100)
    val row = 40
    val column = 50
    canvas.performTouchInput {
      click(
        Offset(
          viewport.x + (column + .5f) * viewport.cellSize,
          viewport.y + (row + .5f) * viewport.cellSize,
        ),
      )
    }
    compose.runOnIdle {
      val slot = column * 100 + row
      assertEquals(
        2,
        document.datBytes()[SaveFormat.TRAP_MASK_RECORDS_FILE_OFFSET + slot].toInt() and 255,
      )
      assertEquals(RecordId(RecordKind.TILE, slot), state.selection)
      assertEquals(null, state.error)
      assertTrue(document.dirty)
    }
  }

  @Test
  fun propertyModalCancelPreservesDocumentAndApplyCommits() {
    val document = SaveDocument.newScenario("Before")
    document.markSaved()
    val originalDat = document.datBytes()
    val originalFac = document.facBytes()
    val revision = document.revision
    val state = EditorState(document).also { it.page = WorkspacePage.SCENARIO }
    show(state)
    compose.onNodeWithContentDescription("Edit Name").performScrollTo().performClick()
    compose.onNode(hasText("Name") and hasSetTextAction()).performTextReplacement("Discarded draft")
    compose.onNodeWithText("Cancel").performClick()
    compose.runOnIdle {
      assertContentEquals(originalDat, document.datBytes())
      assertContentEquals(originalFac, document.facBytes())
      assertEquals(revision, document.revision)
      assertEquals("Before", state.snapshot.name)
      assertFalse(document.dirty)
    }
    compose.onNodeWithContentDescription("Edit Name").performScrollTo().performClick()
    compose
      .onNode(hasText("Name") and hasSetTextAction())
      .assertTextContains("Before")
      .performTextReplacement("Northern Reach")
    compose.onNodeWithText("Apply").performClick()
    compose.onNodeWithText("Apply").assertDoesNotExist()
    compose.runOnIdle {
      assertEquals("Northern Reach", state.snapshot.name)
      assertEquals(revision + 1, document.revision)
      assertTrue(document.dirty)
      assertFalse(originalDat.contentEquals(document.datBytes()))
      assertContentEquals(originalFac, document.facBytes())
    }
  }

  @Test
  fun exportChecksRemainVisibleUntilDocumentChanges() {
    val document = SaveDocument.newScenario().also { it.markSaved() }
    val state = EditorState(document).also { it.bottomOpen = true }
    show(state)
    compose.onNodeWithText("Document structure").assertExists()
    compose.onNodeWithText("Check playable save").performClick()
    compose.onNodeWithText("Playable save checks").assertExists()
    val issue = "Playable export requires at least two active players"
    compose.onNodeWithText(issue).assertIsDisplayed()
    compose.runOnIdle {
      val checks = requireNotNull(state.exportIssues)
      assertTrue(checks.any { it.message == issue })
      assertTrue(state.snapshot.issues.none { it.message == issue })
      assertFalse(document.dirty)
      val checkedRevision = document.revision
      document.markSaved()
      state.refresh("Project saved")
      assertEquals(checkedRevision, document.revision)
      assertEquals(checks, state.exportIssues)
    }
    compose.onNodeWithText("Playable save checks").assertExists()
    compose.onNodeWithText(issue).assertIsDisplayed()
    compose.onNodeWithText("Report").performClick()
    compose.onNodeWithContentDescription("Diagnostics tab").performClick()
    compose.onNodeWithText(issue).assertIsDisplayed()
    compose.runOnIdle {
      state.execute(EditCommand.SetProperty(RecordId(RecordKind.SAVE), "name", "Changed world"))
      assertEquals(null, state.exportIssues)
      assertTrue(document.dirty)
    }
    compose.onNodeWithText("Document structure").assertExists()
    compose.onNodeWithText("Playable save checks").assertDoesNotExist()
    compose.onNodeWithText(issue).assertDoesNotExist()
  }

  @Test
  fun malformedCoordinatesStayInDialogWithoutChangingDocument() {
    val document = SaveDocument.newScenario()
    document.execute(EditCommand.ConfigurePlayer(0, true, true, name = "Amber"))
    document.markSaved()
    val dat = document.datBytes()
    val fac = document.facBytes()
    val revision = document.revision
    val state = EditorState(document).also { it.page = WorkspacePage.ARMIES }
    show(state)
    compose.onNodeWithText("+ Add army").performClick()
    compose.onNodeWithText("Row").performTextReplacement("3.5")
    compose.onNodeWithText("Apply").performClick()
    compose.onNodeWithText("Row must be a whole number.").assertExists()
    compose.runOnIdle {
      assertContentEquals(dat, document.datBytes())
      assertContentEquals(fac, document.facBytes())
      assertEquals(revision, document.revision)
      assertFalse(document.dirty)
    }
    compose.onNodeWithText("Row").performTextReplacement("3")
    compose.onNodeWithText("Apply").performClick()
    compose.onNodeWithText("Row must be a whole number.").assertDoesNotExist()
    compose.onNodeWithText("Apply").assertDoesNotExist()
    compose.runOnIdle { assertEquals(3, state.snapshot.entities.single().row) }
  }

  @Test
  fun rejectedFootprintKeepsInputsAvailableForCorrection() {
    val document = SaveDocument.newScenario()
    document.execute(EditCommand.ConfigurePlayer(0, true, true, name = "Amber"))
    val dat = document.datBytes()
    val fac = document.facBytes()
    val revision = document.revision
    val state = EditorState(document).also { it.page = WorkspacePage.ARMIES }
    show(state)
    compose.onNodeWithText("+ Add army").performClick()
    compose.onNodeWithText("Row").performTextReplacement("100")
    compose.onNodeWithText("Apply").performClick()
    compose.onNodeWithText("Footprint is outside the map").assertExists()
    compose.onNodeWithText("Unable to complete this action").assertDoesNotExist()
    compose.runOnIdle {
      assertContentEquals(dat, document.datBytes())
      assertContentEquals(fac, document.facBytes())
      assertEquals(revision, document.revision)
    }
    compose.onNodeWithText("Row").performTextReplacement("99")
    compose.onNodeWithText("Apply").performClick()
    compose.runOnIdle { assertEquals(99, state.snapshot.entities.single().row) }
  }

  @Test
  fun unsavedCloseCanBeCancelledOrExplicitlyDiscarded() {
    val state = EditorState(SaveDocument.newScenario())
    val guard = UnsavedChangesGuard()
    var closed = false
    guard.request(state.document.dirty) { closed = true }
    compose.setContent {
      EditorWindow(state, actions, guard.confirmationRequired, guard::discard, guard::cancel, {})
    }
    compose.onNodeWithText("Save your changes?").assertExists()
    compose.onNodeWithText("Cancel").performClick()
    compose.runOnIdle {
      assertFalse(closed)
      assertFalse(guard.confirmationRequired)
      assertTrue(state.document.dirty)
      guard.request(state.document.dirty) { closed = true }
    }
    compose.onNodeWithText("Discard").performClick()
    compose.onNodeWithText("Save your changes?").assertDoesNotExist()
    compose.runOnIdle {
      assertTrue(closed)
      assertTrue(state.document.dirty)
    }
  }

  @Test
  fun unsavedCloseWaitsForSuccessfulSaveContinuation() {
    val state = EditorState(SaveDocument.newScenario())
    val guard = UnsavedChangesGuard()
    var closed = false
    var saveSucceeded = false
    var saveAttempts = 0
    guard.request(state.document.dirty) { closed = true }
    compose.setContent {
      EditorWindow(
        state,
        actions,
        guard.confirmationRequired,
        guard::discard,
        guard::cancel,
        {
          guard.saveAndContinue { continueAction ->
            saveAttempts++
            if (saveSucceeded) {
              state.document.markSaved()
              state.refresh()
              continueAction()
            }
          }
        },
      )
    }
    compose.onNodeWithContentDescription("Save project and continue").performClick()
    compose.runOnIdle {
      assertEquals(1, saveAttempts)
      assertFalse(closed, "Cancelling or failing the save must keep the document open")
      assertTrue(state.document.dirty)
      saveSucceeded = true
      guard.request(state.document.dirty) { closed = true }
    }
    compose.onNodeWithContentDescription("Save project and continue").performClick()
    compose.runOnIdle {
      assertEquals(2, saveAttempts)
      assertTrue(closed)
      assertFalse(state.document.dirty)
    }
  }

  @Test
  fun encodingChooserReinterpretsNamesAndUndoPreservesSourceBytes() {
    val document = SaveDocument.newScenario()
    document.execute(EditCommand.ConfigurePlayer(0, true, true, name = "Łódź"))
    document.markSaved()
    val dat = document.datBytes()
    val fac = document.facBytes()
    val state = EditorState(document).also { it.page = WorkspacePage.SCENARIO }
    show(state)
    compose.onNodeWithText("windows-1250 ▾").performClick()
    compose.onNodeWithText("Windows-1252 · Western European").performClick()
    compose.runOnIdle {
      assertEquals("windows-1252", document.encoding)
      assertNotEquals("Łódź", state.snapshot.players.first().name)
      assertContentEquals(dat, document.datBytes())
      assertContentEquals(fac, document.facBytes())
      assertTrue(document.dirty)
    }
    compose.onNodeWithContentDescription("Undo").performClick()
    compose.runOnIdle {
      assertEquals("windows-1250", document.encoding)
      assertEquals("Łódź", state.snapshot.players.first().name)
      assertContentEquals(dat, document.datBytes())
      assertContentEquals(fac, document.facBytes())
      assertFalse(document.dirty)
    }
  }
}
