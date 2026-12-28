package com.lis.clash.desktop

import com.lis.clash.editor.*
import kotlin.test.*

class MapFinderTest {
  private val doc =
    SaveDocument.newScenario().apply {
      execute(EditCommand.ConfigurePlayer(0, true, true, name = "North"))
      execute(EditCommand.CreateArmy(16, 17, 0, 1))
      execute(EditCommand.CreateArmy(6, 17, 0, 1))
      for (col in 20..28) execute(EditCommand.CreateArmy(36, col, 0, 1))
      markSaved()
    }
  private val state = EditorState(doc)

  private fun find(query: String): List<Int> {
    state.mapSearch = query
    return state.mapMatches().map { it.id.slot }
  }

  @Test
  fun coordinateTermsUseWholeRowAndColumnValues() {
    assertEquals(listOf(1), find("6,17"))
    assertEquals(listOf(0), find("16,17"))
    assertEquals(listOf(1), find("north 6, 17"))
    assertEquals(listOf(1), find("lekka 06 , 17"))
    assertTrue(find("6,1").isEmpty())
    assertTrue(find("17,6").isEmpty())
    assertTrue(find("999999999999,17").isEmpty())
    assertFalse(doc.dirty)
  }

  @Test
  fun recordTermsUseWholeSlotsAndCombineWithNamesAndPositions() {
    assertEquals(listOf(1), find("army #1"))
    assertEquals(listOf(10), find("Armia #10"))
    assertEquals(listOf(10), find("#10 36,28"))
    assertTrue(find("#1 36,28").isEmpty())
    assertTrue(find("#999999999999").isEmpty())
    assertEquals(11, find("North").size)
    assertFalse(doc.dirty)
  }
}
