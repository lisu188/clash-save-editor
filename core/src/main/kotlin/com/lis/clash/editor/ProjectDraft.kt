package com.lis.clash.editor

import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.time.Instant
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/** Independent of a user project, the source slot and the interrupted DAT/FAC export journal. */
class ProjectDraft private constructor(private val root: Path, val id: UUID) : AutoCloseable {
  data class Entry(val id: UUID, val modified: Instant, val name: String?)

  data class Restored(val draft: ProjectDraft, val document: SaveDocument)

  private val file = root.resolve("draft-$id.recovery")
  private val lock = file.resolveSibling("draft-$id.lock")
  private var lease: FileChannel? = null
  private lateinit var key: Path
  private var closed = false
  private val generation = AtomicLong()

  /**
   * Take the snapshot on the editing thread. The returned job does all I/O on the caller's worker.
   */
  fun prepareWrite(document: SaveDocument): () -> Boolean {
    val sequence = generation.incrementAndGet()
    val snapshot = document.detachedCopy()
    return {
      synchronized(this) {
        if (closed || sequence != generation.get()) false
        else {
          if (lease == null) {
            Files.createDirectories(root)
            check(acquire()) { "This recovery file is already in use" }
            if (!Files.notExists(file, NOFOLLOW_LINKS)) {
              close()
              error("Recovery file already exists")
            }
          }
          ProjectIO.save(snapshot, file)
          true
        }
      }
    }
  }

  private fun acquire(): Boolean {
    // Opening and closing a second descriptor may release this JVM's POSIX locks.
    key = lock.parent.toRealPath().resolve(lock.fileName)
    synchronized(held) {
      if (!held.add(key)) return false
      try {
        val channel = FileChannel.open(key, CREATE, WRITE, NOFOLLOW_LINKS)
        try {
          if (channel.tryLock() == null) return false
          lease = channel
          return true
        } finally {
          if (lease == null) channel.close()
        }
      } finally {
        if (lease == null) held.remove(key)
      }
    }
  }

  /** Release on unexpected disposal. Keep the last complete checkpoint for the next launch. */
  override fun close() = finish(false)

  /**
   * Called after explicit save, undo to clean, or confirmed discard. Queued jobs cannot recreate
   * it.
   */
  fun discard() = finish(true)

  @Synchronized
  private fun finish(discard: Boolean) {
    if (closed) return
    closed = true
    val channel = lease ?: return
    try {
      if (discard) Files.deleteIfExists(file)
    } finally {
      synchronized(held) {
        try {
          channel.close()
        } finally {
          held.remove(key)
          lease = null
        }
        if (Files.notExists(file, NOFOLLOW_LINKS)) Files.deleteIfExists(lock)
      }
    }
  }

  companion object {
    private val held = mutableSetOf<Path>()

    fun newSession(root: Path) = ProjectDraft(root, UUID.randomUUID())

    fun available(root: Path): List<Entry> {
      if (Files.notExists(root)) return emptyList()
      return Files.newDirectoryStream(root, "draft-*.recovery").use { files ->
        files
          .mapNotNull { path ->
            val name = path.fileName.toString()
            val id =
              runCatching { UUID.fromString(name.removePrefix("draft-").removeSuffix(".recovery")) }
                .getOrNull() ?: return@mapNotNull null
            val draft = ProjectDraft(root, id)
            if (
              name != draft.file.fileName.toString() || !Files.isRegularFile(path, NOFOLLOW_LINKS)
            )
              return@mapNotNull null
            draft.use {
              if (!it.acquire() || !Files.isRegularFile(path, NOFOLLOW_LINKS))
                return@mapNotNull null
              val modified = Files.getLastModifiedTime(path, NOFOLLOW_LINKS).toInstant()
              val title =
                try {
                  ProjectIO.load(path).snapshot().name
                } catch (_: Exception) {
                  null
                }
              Entry(id, modified, title)
            }
          }
          .sortedByDescending { it.modified }
      }
    }

    /** Recheck the lease when the user confirms. An entry from a previous scan can be stale. */
    fun restore(root: Path, id: UUID): Restored {
      val draft = ProjectDraft(root, id)
      check(draft.acquire()) { "This draft is open in another session" }
      try {
        check(Files.isRegularFile(draft.file, NOFOLLOW_LINKS)) {
          "This draft is no longer available"
        }
        return Restored(draft, ProjectIO.load(draft.file).asRecoveredDraft())
      } catch (failure: Throwable) {
        draft.close()
        throw failure
      }
    }
  }
}
