package com.lis.clash.editor.rmg

import com.lis.clash.editor.SaveSlotIO
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes

/** Both targets accept only a previously absent directory under an existing ordinary parent. */
internal fun writeScenarioDirectory(
  directory: Path,
  payloadSize: Long,
  write: (Path) -> Unit,
): Path {
  val target = directory.toAbsolutePath().normalize()
  val parent = requireNotNull(target.parent)
  for (path in generateSequence(parent) { it.parent }) {
    val attrs = Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
    require(attrs.isDirectory && !attrs.isSymbolicLink && !attrs.isOther) {
      "Choose an ordinary local folder"
    }
  }
  val store = Files.getFileStore(parent)
  require(store.usableSpace - payloadSize - 65536L > store.totalSpace / 10) {
    "The export would leave less than 10% free space"
  }
  Files.createDirectory(target)
  try {
    write(target)
  } catch (failure: Exception) {
    // Remove only this new directory if still empty. Never remove a journal or another file.
    runCatching { Files.deleteIfExists(target) }.onFailure { failure.addSuppressed(it) }
    throw failure
  }
  return target
}

/** Produce a new numbered pair with the editor's normal validation and paired-write recovery. */
fun ClassicMap.export(directory: Path, name: String = "Map ${map.seed}"): Path {
  val document = create(name)
  val bytes = document.datBytes().size.toLong() + checkNotNull(document.facBytes()).size
  return writeScenarioDirectory(directory, bytes) { target ->
    SaveSlotIO.export(document, target.resolve("0.dat"), confirmedReplacements = emptySet())
  }
}
