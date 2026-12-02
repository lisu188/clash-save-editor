package com.lis.clash.editor

import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.util.Locale
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

internal object SaveSlotLocks {
    // Keep the registry bounded as users open new paths. Hash collisions only serialize
    // unrelated slots. Use separate files so closing one channel cannot drop another
    // stripe's process-wide POSIX locks. Replacing a DAT cannot invalidate its lock.
    private val stripes = Array(256) { ReentrantLock() }
    private val directory by lazy {
        Files.createDirectories(Path.of(System.getProperty("user.home"), ".clash-save-editor", "slot-locks-v1"))
    }

    fun <T> withLocks(vararg paths: Path, action: (Set<Path>) -> T): T {
        require(paths.isNotEmpty()) { "Specify at least one save slot" }
        val aliases = mutableSetOf<Path>()
        for (path in paths) {
            val absolute = path.toAbsolutePath().normalize()
            require(absolute.fileName != null) { "A save slot must name a file" }
            aliases.add(realOrMissingPath(absolute.parent).resolve(absolute.fileName))
            aliases.add(realOrMissingPath(absolute))
        }
        val indices = aliases.map { path ->
            Math.floorMod(path.toString().lowercase(Locale.ROOT).hashCode(), stripes.size)
        }.distinct().sorted()
        if (stripes.any { it.isHeldByCurrentThread }) {
            check(indices.all { stripes[it].isHeldByCurrentThread }) { "Acquire all save slots together before starting a nested operation" }
            return action(aliases)
        }

        fun acquire(index: Int): T {
            if (index == indices.size) return action(aliases)
            val stripe = indices[index]
            val local = stripes[stripe]
            return local.withLock {
                FileChannel.open(directory.resolve("$stripe.lock"), CREATE, WRITE).use { channel ->
                    channel.lock().use { acquire(index + 1) }
                }
            }
        }
        return acquire(0)
    }

    // Resolve junctions and symlinked parents even for an output that does not exist yet.
    private fun realOrMissingPath(path: Path): Path = try {
        path.toRealPath()
    } catch (missing: NoSuchFileException) {
        val parent = path.parent ?: throw missing
        realOrMissingPath(parent).resolve(path.fileName)
    }
}
