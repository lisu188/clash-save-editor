package com.lis.clash.desktop

import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.HexFormat
import java.util.zip.Inflater

/** Byte ranges and checksums for the four local graphics archives in GOG build 32003. */
internal enum class GraphicsPart(val length: Int, val hash: String, vararg val chunks: Int) {
  INTERFACE(
    21601784,
    "86b43f5e01350d9d9dfbf02a91fd3f83809050474875c2f3c4e640519f437116",
    142427055,
    3205626,
    145632685,
    8469848,
  ),
  MAP(
    28357077,
    "cfee4443248ac36e2d19184f436dede9054d0761e50246677716d86b0bfe0f2e",
    154102537,
    3473244,
    157575785,
    6856780,
  ),
  TITLE(
    5514969,
    "31489538e8b98d180b434151db8260d00edf5ce9dd98e9f80e1d4e0607e3f525",
    164432569,
    3084842,
  ),
  MENU(
    43971758,
    "44f545780f11081cd0d45421eb8b7ed985221ef776319573bbfd89ff6431ccf2",
    186204950,
    4742145,
    190947099,
    4474917,
    195422020,
    5568803,
    200990827,
    7853180,
  ),
}

/**
 * Validates the complete offline setup, then reads only the known graphics ranges. No extraction to
 * disk.
 */
internal class GogGraphics private constructor(private val file: FileChannel) {
  companion object {
    const val INSTALLER_NAME = "setup_clash_1.0_(32003).exe"
    const val LENGTH = 479029728L
    const val HASH = "298ab6b56fc5ae68508037624d27bb198988400482327de32843d2143d692449"
    const val INVALID =
      "Choose the complete English Clash GOG offline installer, version 1.0 (build 32003)."

    fun <T> read(path: Path, progress: (Int) -> Unit = {}, consume: (GogGraphics) -> T): T {
      require(Files.isRegularFile(path)) { "Installer not found. Choose the GOG setup file again." }
      return FileChannel.open(path, StandardOpenOption.READ).use { file ->
        require(file.size() == LENGTH) { INVALID }
        val digest = MessageDigest.getInstance("SHA-256")
        val block = ByteBuffer.allocate(1024 * 1024)
        var percent = -1
        while (file.position() < LENGTH) {
          block.clear()
          require(file.read(block) > 0) { INVALID }
          block.flip()
          digest.update(block)
          val done = (file.position() * 70 / LENGTH).toInt()
          if (done != percent) {
            percent = done
            progress(done)
          }
        }
        require(file.size() == LENGTH && HexFormat.of().formatHex(digest.digest()) == HASH) {
          INVALID
        }
        consume(GogGraphics(file))
      }
    }
  }

  fun read(part: GraphicsPart): GraphicsArchive {
    val result = ByteArray(part.length)
    var written = 0
    for (i in part.chunks.indices step 2) {
      file.position(part.chunks[i].toLong())
      val compressed = ByteBuffer.allocate(part.chunks[i + 1])
      while (compressed.hasRemaining()) require(file.read(compressed) > 0) { INVALID }
      val inflater = Inflater()
      try {
        inflater.setInput(compressed.array())
        while (!inflater.finished()) {
          val count = inflater.inflate(result, written, result.size - written)
          require(count > 0 || inflater.finished()) { INVALID }
          written += count
        }
        require(inflater.remaining == 0) { INVALID }
      } finally {
        inflater.end()
      }
    }
    require(
      written == part.length &&
        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(result)) == part.hash,
    ) {
      INVALID
    }
    return GraphicsArchive(result)
  }
}
