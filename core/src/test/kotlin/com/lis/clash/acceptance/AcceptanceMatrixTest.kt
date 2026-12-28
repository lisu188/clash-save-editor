package com.lis.clash.acceptance

import com.lis.clash.editor.*
import java.nio.file.Path
import kotlin.test.*
import org.junit.jupiter.api.io.TempDir

class AcceptanceMatrixTest {
  @Test
  fun realEditorExportsStayDistinctAcrossRepeatedRuns(@TempDir root: Path) {
    val first = writeMatrix(root)
    val second = writeMatrix(root)
    assertNotEquals(first, second)
    for ((slot, counts) in
      mapOf(
        0 to listOf(100, 100, 2, 4),
        3 to listOf(100, 100, 4, 8),
        6 to listOf(100, 100, 5, 12),
      )) {
      val saved = SaveSlotIO.load(first.resolve("$slot.dat"))
      val project = ProjectIO.load(second.resolve("$slot.clashproj"))
      val report = saved.scenarioReport()
      assertContentEquals(saved.datBytes(), project.datBytes())
      assertContentEquals(saved.facBytes(), project.facBytes())
      assertEquals(
        counts,
        listOf(report.columns, report.rows, report.players.size, saved.snapshot().entities.size),
      )
      if (slot == 6) assertTrue(report.players.all { it.garrison == 1 })
    }
  }
}
