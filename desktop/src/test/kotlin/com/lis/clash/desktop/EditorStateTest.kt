package com.lis.clash.desktop

import androidx.compose.runtime.snapshots.Snapshot
import com.lis.clash.editor.SaveDocument
import com.lis.clash.editor.ScenarioPlan
import com.lis.clash.editor.ScenarioTemplate
import com.lis.clash.editor.StartingSide
import kotlin.test.*

class EditorStateTest {
  @Test
  fun fourCornersOpensWithItsSnapshotAlreadyAvailable() {
    val state = EditorState()
    state.creatingScenario = true
    val map =
      ScenarioPlan(
          "Borderlands",
          ScenarioTemplate.CORNERS,
          52,
          39,
          listOf("North", "South", "East", "West").map { StartingSide(it) },
        )
        .create()
    val prepared = map.snapshot()

    // Read like the toolbar at every observable write, without depending on frame timing.
    Snapshot.observe(
      readObserver = null,
      writeObserver = {
        if (state.hasDocument) {
          assertSame(map, state.document)
          assertTrue(state.snapshot === prepared)
        }
      },
    ) {
      state.installTemplate(map, prepared)
    }

    assertSame(map, state.document)
    assertTrue(state.snapshot === prepared)
    assertEquals(8, state.snapshot.entities.size)
    assertFalse(state.creatingScenario)
  }

  @Test
  fun replacingAnOpenMapNeverPairsItWithAnotherMapsSnapshot() {
    val old = SaveDocument.newScenario("Old map")
    val state = EditorState(old)
    val next = SaveDocument.newScenario("Next map")
    Snapshot.observe(
      readObserver = null,
      writeObserver = {
        val expected = if (state.document === old) "Old map" else "Next map"
        assertEquals(expected, state.snapshot.name)
      },
    ) {
      state.install(next)
    }

    assertSame(next, state.document)
    assertEquals("Next map", state.snapshot.name)
  }
}
