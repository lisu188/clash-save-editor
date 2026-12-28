package com.lis.clash.desktop

import com.lis.clash.editor.*
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.*
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir

class DraftRecoveryTest {
  @Test
  fun delayedSaveNeverMarksLiveProjectCleanOrTouchesItsSource(@TempDir root: Path) = runBlocking {
    val directory = root.resolve("drafts")
    val original = root.resolve("original.clashproj")
    val doc = SaveDocument.newScenario("Workshop")
    ProjectIO.save(doc, original)
    val bytes = Files.readAllBytes(original)
    val state = EditorState()
    state.install(doc, original, original, rememberSource = false)
    state.checkpoint(directory)
    assertFalse(Files.exists(directory))
    state.document.execute(EditCommand.ConfigurePlayer(0, true, true, name = "North"))
    state.refresh()
    state.checkpoint(directory)
    assertTrue(state.document.dirty)
    assertEquals(state.snapshot.revision, state.checkpointRevision)
    assertTrue(ProjectDraft.available(directory).isEmpty())
    state.exported(root.resolve("0.dat"))
    assertNotNull(state.draft)
    state.releaseDraft(discard = false)
    val abandoned = ProjectDraft.available(directory).single()
    val restored = ProjectDraft.restore(directory, abandoned.id)
    val next = EditorState()
    next.restoreDraft(restored, restored.document.snapshot())
    assertNull(next.sourcePath)
    assertNull(next.projectPath)
    assertTrue(next.snapshot.dirty)
    assertContentEquals(doc.datBytes(), next.document.datBytes())
    next.document.markSaved()
    next.refresh()
    assertNull(next.draft)
    assertTrue(ProjectDraft.available(directory).isEmpty())
    assertContentEquals(bytes, Files.readAllBytes(original))
  }

  @Test
  fun undoAndReplacementRetireOnlyTheCurrentDraft(@TempDir root: Path) = runBlocking {
    val clean = SaveDocument.newScenario().apply { markSaved() }
    val state = EditorState(clean)
    clean.execute(EditCommand.ConfigurePlayer(0, true, true, name = "North"))
    state.refresh()
    state.checkpoint(root)
    assertNotNull(state.draft)
    state.undo()
    assertNull(state.draft)
    assertTrue(ProjectDraft.available(root).isEmpty())
    state.redo()
    state.checkpoint(root)
    val first = requireNotNull(state.draft)
    val late = first.prepareWrite(clean)
    state.install(SaveDocument.newScenario("Other"))
    assertFalse(late())
    assertNull(state.draft)
    assertTrue(ProjectDraft.available(root).isEmpty())
  }

  @Test
  fun failedCheckpointKeepsWorkEditableAndRetries(@TempDir root: Path) = runBlocking {
    val directory = Files.writeString(root.resolve("drafts"), "unrelated file")
    val state = EditorState(SaveDocument.newScenario())
    state.checkpoint(directory)
    assertNull(state.checkpointRevision)
    assertNotNull(state.checkpointError)
    assertEquals("unrelated file", Files.readString(directory))
    assertTrue(state.document.dirty)
    Files.move(directory, root.resolve("kept"))
    state.checkpoint(directory)
    assertNotNull(state.checkpointRevision)
    assertNull(state.checkpointError)
    state.releaseDraft(discard = true)
  }
}
