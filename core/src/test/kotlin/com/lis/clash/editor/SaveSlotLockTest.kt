package com.lis.clash.editor

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import org.junit.jupiter.api.io.TempDir
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SaveSlotLockTest {
    @TempDir lateinit var directory: Path

    @Test fun loadAndRecoveryWaitForAWriterBetweenDatAndFacReplacementAcrossJvms() {
        val dat = directory.resolve("0.dat")
        val document = SaveDocument.newScenario()
        Files.write(dat, document.datBytes())
        Files.write(SaveSlotIO.companionPath(dat), document.facBytes()!!)
        Files.writeString(directory.resolve(SavePairCrashProcess.GUARD), SavePairCrashProcess.GUARD_TEXT)
        val editedDat = document.datBytes().apply { this[0] = 42 }
        val editedFac = "; committed facts\n(initial-fact)\n".toByteArray()
        val children = mutableMapOf<String, Process>()
        try {
            SaveSlotIO.writePair(editedDat, editedFac, dat) {
                for (operation in listOf("load", "recover")) {
                    val process = startProbe(operation)
                    children[operation] = process
                    val ready = directory.resolve("$operation.ready")
                    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
                    while (process.isAlive && !Files.exists(ready) && System.nanoTime() < deadline) Thread.sleep(10)
                    assertTrue(Files.exists(ready), Files.readString(directory.resolve("$operation.log")))
                    assertFalse(process.waitFor(300, TimeUnit.MILLISECONDS), "$operation finished while export held the slot")
                }
            }
            for ((operation, process) in children) {
                assertTrue(process.waitFor(20, TimeUnit.SECONDS), "$operation did not resume after commit")
                assertEquals(0, process.exitValue(), Files.readString(directory.resolve("$operation.log")))
            }
            assertContentEquals(editedDat, Files.readAllBytes(directory.resolve("observed.dat")))
            assertContentEquals(editedFac, Files.readAllBytes(directory.resolve("observed.fac")))
            assertEquals("false", Files.readString(directory.resolve("recovery-result")))
        } finally {
            children.values.forEach { if (it.isAlive) it.destroyForcibly().waitFor(10, TimeUnit.SECONDS) }
        }
    }

    private fun startProbe(operation: String): Process {
        val java = ProcessHandle.current().info().command().orElseThrow()
        val classpath = requireNotNull(System.getProperty("clash.test.runtimeClasspath"))
        return ProcessBuilder(java, "-Xmx64m", "-cp", classpath, SaveSlotLockProbe::class.java.name, directory.toString(), operation)
            .redirectErrorStream(true).redirectOutput(directory.resolve("$operation.log").toFile()).start()
    }
}

internal object SaveSlotLockProbe {
    @JvmStatic fun main(args: Array<String>) {
        val directory = Path.of(args[0])
        require(Files.readString(directory.resolve(SavePairCrashProcess.GUARD)) == SavePairCrashProcess.GUARD_TEXT)
        val dat = directory.resolve("0.dat")
        val operation = args[1]
        Files.createFile(directory.resolve("$operation.ready"))
        when (operation) {
            "load" -> {
                val loaded = SaveSlotIO.load(dat)
                Files.write(directory.resolve("observed.dat"), loaded.datBytes())
                Files.write(directory.resolve("observed.fac"), requireNotNull(loaded.facBytes()))
            }
            "recover" -> Files.writeString(directory.resolve("recovery-result"), SaveSlotIO.recover(dat).toString())
            else -> error("Unknown lock probe operation")
        }
    }
}
