package com.lis.clash.desktop

import java.awt.image.BufferedImage
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A read-only view over an LLRS graphics tree. Offsets in subdirectories are archive-relative. */
internal class GraphicsArchive(data: ByteArray) {
  private val files = mutableMapOf<String, ByteBuffer>()

  init {
    val input = ByteBuffer.wrap(data).asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN)
    require(input.limit() >= 20 && input.getInt(0) == 0x73726c6c && input.getInt(4) == 1)
    val visited = mutableSetOf<Int>()
    fun directory(parent: String, start: Int, count: Int, depth: Int) {
      require(depth <= 6 && visited.add(start) && start in 20..input.limit())
      require(count in 0..minOf(4096, (input.limit() - start) / 26))
      for (i in 0 until count) {
        val entry = start + 26 * i
        val kind = input.getInt(entry + 14)
        if (kind == 0) continue
        val name = buildString {
          for (j in 0 until 14) {
            val code = input.get(entry + j).toInt() and 255
            if (code == 0) break
            append(code.toChar())
          }
        }
        val offset = input.getInt(entry + 18)
        val length = input.getInt(entry + 22)
        require(offset in 20..input.limit() && length in 0..(input.limit() - offset))
        when (kind) {
          1 -> files[parent + name] = input.slice(offset, length).order(ByteOrder.LITTLE_ENDIAN)
          2 ->
            if (depth != 0 || name == "GFX") {
              // A directory has a four-byte number of used records followed by a sparse table.
              require(length % 26 == 0 && offset <= input.limit() - 4)
              directory(parent + name + "/", offset + 4, length / 26, depth + 1)
            }
        }
      }
    }
    directory("", 20, input.getInt(8), 0)
  }

  fun bytes(name: String): ByteArray {
    val buffer = files.getValue(name)
    return ByteArray(buffer.limit()).also { buffer.get(0, it) }
  }

  fun sprite(name: String, index: Int, palette: IntArray): BufferedImage? {
    val buffer = files["$name.S32"] ?: return null
    require(index in 0 until 1024 && buffer.limit() >= 4096)
    if (buffer.getInt(index * 4) == 0) return null
    return decodeSprite(buffer, index, palette)
  }
}

/**
 * S32 frames consist of counted literal and transparent spans. A zero refers back to one span,
 * including spans in earlier frames of the same sprite set.
 */
internal fun decodeSprite(input: ByteBuffer, index: Int, palette: IntArray): BufferedImage {
  require(palette.size == 256 && index in 0 until 1024 && input.limit() >= 4096)
  val b = input.duplicate().order(ByteOrder.LITTLE_ENDIAN)
  val start = b.getInt(index * 4)
  require(start in 4096..(b.limit() - 10))
  val end =
    (index + 1 until 1024).firstOrNull { b.getInt(it * 4) != 0 }?.let { b.getInt(it * 4) }
      ?: b.limit()
  require(end in (start + 10)..b.limit())
  val width = b.getShort(start).toInt()
  val height = b.getShort(start + 2).toInt()
  require(width in 1..640 && height in 1..480 && b.getShort(start + 4).toInt() == 0)
  val pixels = IntArray(width * height)
  var cursor = start + 10
  var pixel = 0
  for (row in 1..height) {
    val until = row * width
    while (pixel < until) {
      require(cursor < end)
      var source = cursor
      val link = b.get(cursor).toInt() == 0
      if (link) {
        require(end - cursor >= 5)
        val distance = b.getInt(cursor + 1)
        require(distance in 2..(cursor + 1 - 4096))
        source = cursor + 1 - distance
      }
      val command = b.get(source++).toInt() and 255
      val count = command and 127
      require(count in 1..(until - pixel))
      if (command < 128) {
        require(source + count <= if (link) cursor else end)
        repeat(count) { pixels[pixel++] = palette[b.get(source++).toInt() and 255] }
      } else pixel += count
      cursor = if (link) cursor + 5 else source
    }
  }
  require(cursor == end)
  return BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).apply {
    setRGB(0, 0, width, height, pixels, 0, width)
  }
}
