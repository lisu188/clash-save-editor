package com.lis.clash.desktop

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SaveTargetTest {
    @Test fun `slot confirmation names every preexisting destination after adding the extension`(@TempDir dir: Path) {
        val selected = dir.resolve("0")
        val dat = dir.resolve("0.dat")
        val fac = dir.resolve("0.fac")
        assertEquals(FileChoice(dat), chooseSaveTarget(selected, "dat") { error("New pair needs no confirmation") })

        Files.writeString(fac, "original")
        val backupNotice = " Recovery backups of existing files will be kept."
        assertNull(chooseSaveTarget(selected, "dat") {
            assertEquals("Replace 0.fac?$backupNotice", it)
            false
        })
        assertEquals("original", Files.readString(fac))

        Files.createFile(dat)
        assertEquals(FileChoice(dat, setOf(dat, fac)), chooseSaveTarget(dat, "dat") {
            assertEquals("Replace 0.dat and 0.fac?$backupNotice", it)
            true
        })
        Files.delete(fac)
        assertEquals(FileChoice(dat, setOf(dat)), chooseSaveTarget(dat, "dat") {
            assertEquals("Replace 0.dat?$backupNotice", it)
            // A companion that appears while the prompt is open was never presented to the user.
            Files.createFile(fac)
            true
        })
    }

    @Test fun `project confirmation concerns only the project`(@TempDir dir: Path) {
        Files.createFile(dir.resolve("0.fac"))
        val project = dir.resolve("0.clashproj")
        assertEquals(FileChoice(project), chooseSaveTarget(project, "clashproj") { error("Project is new") })
        Files.createFile(project)
        assertNull(chooseSaveTarget(project, "clashproj") {
            assertEquals("Replace 0.clashproj?", it)
            false
        })
    }
}
