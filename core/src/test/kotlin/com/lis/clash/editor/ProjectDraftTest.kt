package com.lis.clash.editor

import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.test.*
import org.junit.jupiter.api.io.TempDir

class ProjectDraftTest {
  @Test
  fun snapshotIsDetachedAndJobsCannotReviveADiscardedDraft(@TempDir root: Path) {
    val session = ProjectDraft.newSession(root)
    val document = SaveDocument.newScenario("Workshop")
    document.execute(EditCommand.ConfigurePlayer(0, true, true, name = "North"))
    val old = session.prepareWrite(document)
    document.execute(EditCommand.CreateArmy(3, 5, 0, 1))
    val dat = document.datBytes()
    val fac = document.facBytes()
    val latest = session.prepareWrite(document)
    document.undo()
    assertTrue(latest())
    assertFalse(old())
    assertTrue(document.dirty)
    assertTrue(document.canRedo)
    assertTrue(ProjectDraft.available(root).isEmpty())
    assertFailsWith<IllegalStateException> { ProjectDraft.restore(root, session.id) }
    session.close()
    val entry = ProjectDraft.available(root).single()
    assertEquals("Workshop", entry.name)
    val (draft, restored) = ProjectDraft.restore(root, entry.id)
    assertContentEquals(dat, restored.datBytes())
    assertContentEquals(fac, restored.facBytes())
    assertFalse(restored.canUndo)
    assertTrue(restored.dirty)
    assertFalse(restored.history().single().saved)
    val job = draft.prepareWrite(restored)
    ProjectIO.save(restored, root.resolve("kept.clashproj"))
    draft.discard()
    assertFalse(job())
    assertFalse(restored.dirty)
    assertTrue(ProjectDraft.available(root).isEmpty())
    assertContentEquals(dat, ProjectIO.load(root.resolve("kept.clashproj")).datBytes())
    assertEquals(1L, Files.list(root).use { it.count() })
  }

  @Test
  fun malformedDraftDoesNotHideOthersAndRemainsUntouched(@TempDir root: Path) {
    val invalid = UUID.randomUUID()
    val bad = Files.writeString(root.resolve("draft-$invalid.recovery"), "truncated")
    Files.writeString(root.resolve("draft-user.recovery"), "unrelated")
    ProjectDraft.newSession(root).use { it.prepareWrite(SaveDocument.newScenario("OK"))() }
    val entries = ProjectDraft.available(root)
    assertEquals(2, entries.size)
    assertEquals("OK", entries.single { it.id != invalid }.name)
    assertNull(entries.single { it.id == invalid }.name)
    assertFails { ProjectDraft.restore(root, invalid) }
    assertEquals(entries, ProjectDraft.available(root))
    assertEquals("truncated", Files.readString(bad))
  }

  @Test
  fun abruptExitReleasesOnlyTheCrashedSessionsCheckpoint(@TempDir root: Path) {
    val current = ProjectDraft.newSession(root)
    assertTrue(current.prepareWrite(SaveDocument.newScenario("Current"))())
    val path = root.resolve("synthetic-crash")
    Files.createDirectory(path)
    Files.writeString(path.resolve("marker"), "Disposable draft test")
    val suffix = if (System.getProperty("os.name").startsWith("Windows")) ".exe" else ""
    val java = Path.of(System.getProperty("java.home"), "bin", "java$suffix")
    val log = path.resolve("process.log")
    val child =
      ProcessBuilder(
          java.toString(),
          "-Xmx96m",
          "-cp",
          requireNotNull(System.getProperty("clash.test.runtimeClasspath")),
          CrashDraftProcess::class.java.name,
          path.toString(),
          current.id.toString(),
        )
        .redirectErrorStream(true)
        .redirectOutput(log.toFile())
        .start()
    try {
      assertTrue(child.waitFor(30, TimeUnit.SECONDS))
      assertEquals(75, child.exitValue(), Files.readString(log))
      val entry = ProjectDraft.available(root).single()
      assertEquals("After crash", entry.name)
      val (session, document) = ProjectDraft.restore(root, entry.id)
      assertTrue(document.dirty)
      assertEquals("windows-1250", document.encoding)
      assertContentEquals(SaveDocument.newScenario("After crash").datBytes(), document.datBytes())
      session.discard()
      assertTrue(ProjectDraft.available(root).isEmpty())
    } finally {
      if (child.isAlive) child.destroyForcibly().waitFor(10, TimeUnit.SECONDS)
      current.discard()
    }
  }
}

internal object CrashDraftProcess {
  @JvmStatic
  fun main(args: Array<String>) {
    val path = Path.of(args[0])
    check(
      path.fileName.toString() == "synthetic-crash" &&
        Files.readString(path.resolve("marker")) == "Disposable draft test",
    )
    check(ProjectDraft.available(path.parent).isEmpty())
    check(runCatching { ProjectDraft.restore(path.parent, UUID.fromString(args[1])) }.isFailure)
    val draft = ProjectDraft.newSession(path.parent)
    val doc = SaveDocument.newScenario("Before crash")
    check(draft.prepareWrite(doc)())
    check(draft.prepareWrite(SaveDocument.newScenario("After crash"))())
    Runtime.getRuntime().halt(75)
  }
}
