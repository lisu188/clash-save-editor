package com.lis.clash.desktop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import com.lis.clash.editor.SaveDocument
import com.lis.clash.editor.rmg.*
import java.nio.file.Files
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalTestApi::class)
@Suppress("DEPRECATION")
class GeneratorUiTest {
  @get:Rule val folder = TemporaryFolder()

  @Test
  fun seedsZoomAndSlotCapacityStayInRange() {
    assertEquals(4294967295L, parseSeed("4294967295"))
    assertEquals(0L, parseSeed("0"))
    assertEquals(0L, parseSeed("0000000000"))
    assertEquals(null, parseSeed("00000000000"))
    for (value in
      listOf("4294967296", "+1", "-1", "1.5", "", " ", "1234567890123456789012")) assertEquals(
      null,
      parseSeed(value),
    )
    val settings =
      RandomSettings(
        RandomMapPlan(4, players = 4, humans = 3, wardens = Wardens.MONSTERS, roads = false),
      )
    assertEquals(Wardens.NONE, settings.withPlayers(5).plan.wardens)
    val duel = settings.withLayout(Layout.RIVER_DUEL).plan
    assertEquals(2, duel.humans)
    assertEquals(2, duel.players)
    assertTrue(duel.roads)
    assertFalse(duel.guarded)
    val camera = PreviewCamera().scale(2f, .25f, .75f)
    assertEquals(Offset(.25f, .75f), camera.at(.25f, .75f))
    assertEquals(Offset(1f, 1f), camera.move(2f, 2f).at(1f, 1f))
    assertEquals(PreviewCamera(), camera.scale(.5f))
    assertEquals(16f, camera.focus(.5f, .5f).scale(80f).zoom)
  }

  @Test
  fun inspectClassicOwnersAndGarrisonsAcrossTheWholeFootprint() {
    val plan = RandomMapPlan(42, wardens = Wardens.HEAVY, traps = true)
    val preview = RandomPreview(RandomSettings(plan), null)
    val map = preview.map
    fun inspect(at: Place) = preview.inspect(at, PreviewLayer.OBJECTS, UiLanguage.POLISH)
    val castle = map.starts.last()
    for (dy in 0..1) for (dx in 0..1) {
      val info = inspect(Place(castle.at.row + dy, castle.at.column + dx))
      assertTrue("Wardens · Zamek · Centrum" in info.title)
      assertEquals("Garnizon · 2 × Halabardnik, Kusznik, Rycerstwo", info.detail)
    }
    val scouts = map.armies.first { it.owner == 1 && it.units == listOf(5, 5) }
    assertEquals("2 × Lekka jazda", inspect(scouts.at).detail)
    assertTrue("Blue · Pułapka" in inspect(map.traps.single { it.owner == 1 }.at).title)
    assertTrue("Red · Wieża strażnicza" in inspect(map.towers.single { it.owner == 0 }.at).title)
    assertEquals(Wardens.HEAVY.patrol, castle.garrison)
  }

  @Test
  fun aNewSeedInvalidatesThePreviewAndOnlyOpeningClassicRequestsDiscard() {
    runDesktopComposeUiTest(width = 1180, height = 820) {
      val old = SaveDocument.newScenario("Keep this map")
      val state = EditorState(old).apply { lastRandomMap = RandomSettings(RandomMapPlan(7)) }
      val guard = UnsavedChangesGuard()
      val actions =
        EditorActions(
          {},
          {},
          {},
          {},
          {},
          {},
          replaceWithGenerated = { guard.request(state.document.dirty, it) },
        )
      setContent {
        EditorWindow(state, actions, guard.confirmationRequired, guard::discard, guard::cancel, {})
      }
      fun open() {
        onNodeWithText("File").performClick()
        onNodeWithText("Random map…").performClick()
      }
      fun loaded(seed: String) {
        waitUntil(timeoutMillis = 30000) {
          onAllNodesWithContentDescription("Map preview · 100 × 100 · Seed $seed")
            .fetchSemanticsNodes()
            .isNotEmpty()
        }
      }
      open()
      loaded("7")
      val towerHint = "Computer players may dismantle their watchtowers on turn one."
      onNodeWithText(towerHint).assertExists()
      onNodeWithText("Watchtowers").performClick()
      onNodeWithText(towerHint).assertDoesNotExist()
      onNodeWithText("Watchtowers").performClick()
      loaded("7")
      onNodeWithText("Seed").performTextReplacement("4294967296")
      onNodeWithText("Open in editor").assertIsNotEnabled()
      onNodeWithText("Enter a seed from 0 to 4294967295.").assertIsDisplayed()
      onNodeWithText("Seed").performTextReplacement("42")
      loaded("42")
      onNodeWithText("Zones").performClick()
      onNodeWithText("Roll again").performClick()
      onNodeWithContentDescription("Previous seed").performClick()
      loaded("42")
      onNodeWithText("Zones").assertIsSelected()
      onNode(hasContentDescription("Players") and hasText("2")).performClick()
      onNode(hasText("5") and hasClickAction()).performClick()
      onNodeWithContentDescription("Wardens").assertIsNotEnabled()
      onNodeWithText("Ring").performClick()
      loaded("42")
      onNodeWithText("Cancel").performClick()
      runOnIdle {
        assertSame(old, state.document)
        assertFalse(guard.confirmationRequired)
      }
      open()
      loaded("42")
      onNodeWithText("Open in editor").performClick()
      waitUntil(timeoutMillis = 30000) { guard.confirmationRequired }
      runOnIdle { assertSame(old, state.document) }
      onNodeWithText("Cancel").performClick()
      runOnIdle { assertSame(old, state.document) }
      open()
      loaded("42")
      onNodeWithText("Open in editor").performClick()
      waitUntil(timeoutMillis = 30000) { guard.confirmationRequired }
      onNodeWithText("Discard").performClick()
      runOnIdle {
        assertEquals(5, state.snapshot.players.count { it.active })
        assertEquals("Map 42", state.snapshot.name)
        assertTrue(state.document.dirty)
        assertTrue(state.document.validate(true).isEmpty())
        assertContentEquals(
          RandomMapPlan(42, Layout.RING, players = 5).generate().create().datBytes(),
          state.document.datBytes(),
        )
      }
    }
  }

  @Test
  fun copySettingsAndPasteIntoSeedRecreatesTheOriginalStart() {
    val plan =
      RandomMapPlan(
        13,
        Layout.RING,
        players = 4,
        humans = 2,
        climate = Climate.WOODED,
        roads = false,
      )
    val state = EditorState().apply { install(plan.generate().create()) }
    var copied = ""
    runDesktopComposeUiTest(width = 980, height = 700) {
      val actions = EditorActions({}, {}, {}, {}, {}, {})
      setContent {
        StudioTheme(false) { RandomMapDialog(state, actions, copy = { copied = it }) }
      }
      fun awaitMap(seed: Long) {
        waitUntil(timeoutMillis = 30000) {
          onAllNodesWithContentDescription("Map preview · 100 × 100 · Seed $seed")
            .fetchSemanticsNodes()
            .isNotEmpty()
        }
      }
      awaitMap(13)
      onNodeWithText("Copy settings").performClick()
      runOnIdle { assertEquals(plan.code(), copied) }
      onNodeWithText("River duel").performClick()
      onNodeWithText("Seed").performTextReplacement("RMG1/invalid")
      onNodeWithText("Open in editor").assertIsNotEnabled()
      onNodeWithText("Seed").performTextReplacement("24")
      awaitMap(24)
      onNodeWithText("Seed").performTextReplacement(copied)
      awaitMap(13)
      onNodeWithText("Ring").assertIsSelected()
      onNodeWithText("Roads").assertIsOff()
      runOnIdle { assertEquals(plan, state.lastRandomMap?.plan) }
    }
  }

  @Test
  fun hdExportUsesTheShownSeedAndLeavesTheEditedSaveAlone() {
    val directory = folder.newFolder().toPath()
    val old = SaveDocument.newScenario("Keep this map")
    val state =
      EditorState(old).apply { lastRandomMap = RandomSettings(RandomMapPlan(42), hd = true) }
    var copied = ""
    var attempts = 0
    runDesktopComposeUiTest(width = 1024, height = 740) {
      val actions =
        EditorActions(
          {},
          {},
          {},
          {},
          {},
          {},
          replaceWithGenerated = { error("unexpected replacement") },
        )
      setContent {
        StudioTheme(false) {
          RandomMapDialog(
            state,
            actions,
            chooseParent = {
              attempts++
              if (attempts == 1) null else directory
            },
            copy = { copied = it },
          )
        }
      }
      waitUntil(timeoutMillis = 45000) {
        onAllNodesWithContentDescription("Map preview · 200 × 200 · Seed 42")
          .fetchSemanticsNodes()
          .isNotEmpty()
      }
      val starts = World200.generate(42).map.starts
      repeat(3) { start ->
        onNodeWithContentDescription("Next starting castle").performClick()
        onNodeWithContentDescription("Zoom in").assertIsNotEnabled()
        val castle = starts[start % 2]
        onNodeWithText(
            "X ${castle.at.column}   Y ${castle.at.row} · ${castle.player.name} · Castle",
            substring = true,
          )
          .assertIsDisplayed()
      }
      onNodeWithContentDescription("Fit map").performClick()
      onNodeWithContentDescription("Zoom in").assertIsEnabled()
      onNodeWithText("Copy seed").performClick()
      runOnIdle { assertEquals("42", copied) }
      val output = directory.resolve("World200-42")
      onNodeWithText("Export HD files…").performClick()
      waitUntil(timeoutMillis = 10000) { !state.busy }
      assertFalse(Files.exists(output))
      onNodeWithText("Export HD files…").performClick()
      waitUntil(timeoutMillis = 10000) {
        Files.exists(output.resolve("scenario.json")) && !state.busy
      }
      for ((file, bytes) in World200.generate(42).scenarioFiles()) {
        assertContentEquals(bytes, Files.readAllBytes(output.resolve(file)))
      }
      onNodeWithText("Export HD files…").performClick()
      waitUntil(timeoutMillis = 10000) { !state.busy }
      onNodeWithText("A folder with this seed already exists.", substring = true)
        .assertIsDisplayed()
      runOnIdle {
        assertSame(old, state.document)
        assertTrue(state.document.dirty)
      }
    }
  }
}
