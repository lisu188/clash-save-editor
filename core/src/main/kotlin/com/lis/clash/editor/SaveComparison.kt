package com.lis.clash.editor

import com.lis.clash.SaveFormat as F
import java.nio.charset.Charset
import java.util.Arrays

/**
 * A field is counted once, even when it is a unit inside a formation. Offsets include the DAT
 * label.
 */
data class FieldChange(
  val label: String,
  val offset: Int,
  val length: Int,
  val differentBytes: Int,
  val before: String,
  val after: String,
  val unresolved: Boolean = false,
)

data class RecordChange(val id: RecordId, val fields: List<FieldChange>)

data class FactChange(val name: String, val removed: Int, val added: Int)

data class SaveComparison(
  val records: List<RecordChange>,
  val beforeEncoding: String,
  val afterEncoding: String,
  val beforeFacSize: Int?,
  val afterFacSize: Int?,
  val companionChanged: Boolean,
  /** Null means one side could not be parsed. An empty list may also mean whitespace-only edits. */
  val facts: List<FactChange>?,
  val facLineEndingsOnly: Boolean = false,
) {
  val changedBytes = records.sumOf { it.fields.sumOf(FieldChange::differentBytes) }
  val orders = records.filter { it.fields.any { f -> f.label == "Movement orders" } }
  val unresolved = records.sumOf { it.fields.count(FieldChange::unresolved) }
  val identical
    get() = records.isEmpty() && !companionChanged && beforeEncoding == afterEncoding

  fun report(): String = buildString {
    appendLine(
      "DAT · $changedBytes changed bytes · ${records.size} records · ${orders.size} movement orders",
    )
    appendLine("Encoding · $beforeEncoding → $afterEncoding")
    appendLine(
      "FAC · ${beforeFacSize?:"absent"} → ${afterFacSize?:"absent"} · ${if(companionChanged)"changed" else "unchanged"}",
    )
    if (facLineEndingsOnly) appendLine("Only FAC line endings changed")
    if (facts == null) appendLine("FAC could not be parsed")
    facts?.forEach { appendLine("  ${it.name} · −${it.removed} +${it.added}") }
    for (record in records) {
      val id = record.id
      appendLine("${id.kind} #${id.slot}" + (id.unitSlot?.let { " · unit $it" } ?: ""))
      for (field in record.fields) appendLine(
        "  @${field.offset} ${field.label} · ${field.before} → ${field.after}  (${field.differentBytes} bytes)",
      )
    }
  }
}

/** Compare a selected reference with the current document. No serialization or normalization. */
fun compareSaves(before: SaveDocument, after: SaveDocument): SaveComparison {
  val left = before.facBytes()
  val right = after.facBytes()
  val facChanged = !left.contentEquals(right)
  val facts =
    if (!facChanged) emptyList()
    else
      try {
        fun forms(bytes: ByteArray?) =
          bytes
            ?.let { FacDocument.parse(it).forms.map { f -> f.atoms }.groupingBy { it }.eachCount() }
            .orEmpty()
        val a = forms(left)
        val b = forms(right)
        (a.keys + b.keys)
          .groupBy { it.firstOrNull() ?: "(empty)" }
          .mapNotNull { (name, list) ->
            var added = 0
            var removed = 0
            list.forEach { key ->
              val delta = (b[key] ?: 0) - (a[key] ?: 0)
              if (delta > 0) added += delta else removed -= delta
            }
            if (added + removed == 0) null else FactChange(name.take(80), removed, added)
          }
          .sortedBy { it.name }
      } catch (_: IllegalArgumentException) {
        null
      } catch (_: IllegalStateException) {
        null
      }
  val records = DatComparison(before, after).scan()
  return SaveComparison(
    records,
    before.encoding,
    after.encoding,
    left?.size,
    right?.size,
    facChanged,
    facts,
    facChanged && left != null && right != null && sameFacLines(left, right),
  )
}

/** The original game writes CRLF. Compare in place so every other byte stays significant. */
private fun sameFacLines(a: ByteArray, b: ByteArray): Boolean {
  fun ByteArray.atCrlf(i: Int) =
    this[i] == 13.toByte() && i + 1 < size && this[i + 1] == 10.toByte()
  var i = 0
  var j = 0
  while (i < a.size && j < b.size) {
    if (a.atCrlf(i)) i++
    if (b.atCrlf(j)) j++
    if (a[i++] != b[j++]) return false
  }
  return i == a.size && j == b.size
}

private class DatComparison(before: SaveDocument, after: SaveDocument) {
  private val a = before.datBytes()
  private val b = after.datBytes()
  private val from = Charset.forName(before.encoding)
  private val to = Charset.forName(after.encoding)
  private val result = linkedMapOf<RecordId, MutableList<FieldChange>>()

  private fun same(p: Int, n: Int) = Arrays.equals(a, p, p + n, b, p, p + n)

  private fun ByteArray.number(p: Int, n: Int, signed: Boolean = false): Long {
    var v = if (signed && this[p + n - 1] < 0) -1L else 0L
    for (i in n - 1 downTo 0) v = (v shl 8) or (this[p + i].toLong() and 255L)
    return v
  }

  private fun ByteArray.hex(p: Int, n: Int) =
    (p until minOf(p + n, p + 12)).joinToString(" ") {
      (this[it].toInt() and 255).toString(16).padStart(2, '0')
    } + if (n > 12) " …" else ""

  private inner class Fields(val id: RecordId, val base: Int) {
    fun change(
      at: Int,
      n: Int,
      name: String,
      unknown: Boolean = false,
      render: (ByteArray, Int) -> String,
    ) {
      val p = base + at
      if (same(p, n)) return
      var first = p
      while (a[first] == b[first]) first++
      val count = (p until p + n).count { a[it] != b[it] }
      var old = render(a, p)
      var new = render(b, p)
      if (old == new) {
        val size = minOf(p + n - first, 12)
        old += " [@$first ${a.hex(first,size)}]"
        new += " [@$first ${b.hex(first,size)}]"
      }
      result.getOrPut(id) { mutableListOf() }.add(FieldChange(name, p, n, count, old, new, unknown))
    }

    fun int(at: Int, n: Int, name: String, signed: Boolean = false, mask: Long = -1L) =
      change(at, n, name) { bytes, p -> (bytes.number(p, n, signed) and mask).toString() }

    fun text(at: Int, n: Int, name: String) =
      change(at, n, name) { bytes, p ->
        val end = (p until p + n).firstOrNull { bytes[it] == 0.toByte() } ?: p + n
        String(bytes, p, end - p, if (bytes === a) from else to).replace(Regex("[\\p{Cntrl}]"), " ")
      }

    fun raw(
      at: Int,
      n: Int,
      name: String = "Unresolved +$at",
      unknown: Boolean = name.startsWith("Unresolved"),
    ) = change(at, n, name, unknown) { bytes, p -> bytes.hex(p, n) }

    fun orders() {
      val oldCount = a.number(base + 316, 4, true).toInt()
      val newCount = b.number(base + 316, 4, true).toInt()
      val active =
        if (oldCount !in 0..100 || newCount !in 0..100) 404 else 4 + 4 * maxOf(oldCount, newCount)
      change(316, active, "Movement orders") { bytes, p ->
        val count = bytes.number(p, 4, true).toInt()
        when (count) {
          0 -> "None"
          in 1..100 -> {
            val last = p + 4 + (count - 1) * 4
            "$count waypoint(s) to ${bytes.number(last+1,1)},${bytes.number(last,1)} · cost ${bytes.number(last+2,2)}"
          }
          else -> "Invalid count $count"
        }
      }
      if (active < 404) raw(316 + active, 404 - active, "Unused waypoint bytes")
    }
  }

  private inline fun record(id: RecordId, p: Int, n: Int, read: Fields.() -> Unit) {
    if (!same(p, n)) Fields(id, p).read()
  }

  private fun unit(id: RecordId, p: Int) =
    record(id, p, 31) {
      int(0, 2, "Unit type", true)
      int(2, 1, "Owner")
      raw(3, 5)
      int(8, 1, "Action points")
      int(
        9,
        1,
        if (a.number(p, 2) in 31L..32L || b.number(p, 2) in 31L..32L) "Cargo quantity"
        else "Health",
      )
      int(10, 1, "Fatigue")
      int(11, 1, "Morale")
      int(12, 1, "Status, order and volleys")
      int(13, 1, "State flags")
      raw(14, 4)
      raw(18, 4, "Transient unit state")
      int(22, 1, "Secondary flags")
      raw(23, 8)
    }

  fun scan(): List<RecordChange> {
    if (a.contentEquals(b)) return emptyList()
    val save = RecordId(RecordKind.SAVE)
    record(save, 0, 16) { text(0, 16, "Save name") }
    record(save, F.MAP_WIDTH_FILE_OFFSET, 24) {
      int(0, 4, "Columns")
      int(4, 4, "Rows")
      int(8, 4, "Camera left", true)
      int(12, 4, "Camera top", true)
      int(16, 1, "Map theme")
      int(17, 4, "Mission", true)
      int(21, 1, "Mission failed")
      int(22, 2, "Turn")
    }
    record(save, F.TURN_OWNER_FILE_OFFSET, 8) {
      int(0, 4, "Turn owner", true)
      int(4, 4, "Viewed player", true)
    }
    record(save, F.PORT_ROW_FILE_OFFSET, 24) {
      listOf(
          "Port column",
          "Port row",
          "Reinforcement turn",
          "Reinforcement ready",
          "Reinforcement units",
          "Shore variant",
        )
        .forEachIndexed { i, name -> int(i * 4, 4, name, true) }
    }
    record(RecordId(RecordKind.OPTIONS), F.OPTIONS_FILE_OFFSET, F.OPTIONS_SIZE) {
      listOf("Transitions", "Grid", "Status", "Fast movement", "Music", "Sound").forEachIndexed {
        i,
        name ->
        int(i * 4, 4, name)
      }
      int(24, 1, "Scroll speed")
      int(25, 1, "Sound volume")
      int(26, 1, "Music volume / brightness", true)
    }
    repeat(F.PLAYER_RECORD_COUNT) { slot ->
      record(
        RecordId(RecordKind.PLAYER, slot),
        F.PLAYER_RECORDS_FILE_OFFSET + slot * F.PLAYER_RECORD_SIZE,
        F.PLAYER_RECORD_SIZE,
      ) {
        int(0, 4, "Active")
        text(4, 11, "Name")
        int(15, 4, "Camera left", true)
        int(19, 4, "Camera top", true)
        int(23, 4, "Minimap")
        int(27, 4, "Human control")
        int(31, 4, "AI intelligence")
        raw(35, 4)
        int(39, 4, "Religion")
        int(43, 4, "Starting building", true)
        int(47, 1, "Technology", mask = 7)
        int(48, 1, "Reported technology", mask = 7)
        int(49, 4, "Battle action")
        int(53, 4, "Idle turns")
        raw(57, 1300, "Revealed tiles")
        raw(1357, 60, "Prisoner transfers")
        raw(1417, 2)
        int(1419, 1, "Queen relationship", true)
        int(1420, 1, "Queen portrait")
        int(1421, 2, "Relationship check")
      }
    }
    repeat(F.ARMY_RECORD_COUNT) { slot ->
      val p = F.ARMY_RECORDS_FILE_OFFSET + slot * F.ARMY_RECORD_SIZE
      if (same(p, F.ARMY_RECORD_SIZE)) return@repeat
      Fields(RecordId(RecordKind.ARMY, slot), p).apply {
        int(0, 2, "Column", true)
        int(2, 2, "Row", true)
        int(4, 1, "Owner")
        int(5, 1, "Facing")
        orders()
        int(720, 1, "Hidden")
        raw(721, 4, "Transient fact handle")
      }
      repeat(10) { unit(RecordId(RecordKind.ARMY_UNIT, slot, it), p + 6 + it * 31) }
    }
    repeat(F.BUILDING_RECORD_COUNT) { slot ->
      val p = F.BUILDING_RECORDS_FILE_OFFSET + slot * F.BUILDING_RECORD_SIZE
      if (same(p, F.BUILDING_RECORD_SIZE)) return@repeat
      Fields(RecordId(RecordKind.BUILDING, slot), p).apply {
        int(0, 1, "Column")
        int(1, 1, "Row")
        int(2, 1, "Owner")
        int(3, 1, "Appearance")
        int(4, 1, "Building type", true)
        text(5, 11, "Name")
        int(16, 2, "Construction", true)
        raw(390, 12, "Training and repair")
        raw(402, 12, "Unit licences")
        int(414, 1, "Active licence", true)
        int(415, 1, "Production turns")
        int(416, 1, "Add-ons", mask = 31)
        raw(417, 3)
        int(420, 1, "Construction lock", mask = 1)
        int(421, 1, "Wall strength")
        raw(422, 7, "Wall integrity")
        int(429, 1, "Upgrade timer")
        int(430, 2, "Population", mask = 4095)
        change(432, 2, "Population growth") { bytes, at ->
          ((bytes.number(at, 2).toInt() shl 20) shr 20).toString()
        }
        int(434, 1, "Satisfaction", true)
        int(435, 1, "Plague", mask = 7)
        int(436, 1, "Tax", mask = 63)
        raw(437, 1)
        int(438, 4, "Treasury")
        int(442, 2, "Gold income")
        int(444, 1, "Technology", mask = 7)
        raw(445, 18, "Prisoners")
        raw(463, 4, "Transient fact handle")
      }
      repeat(12) { unit(RecordId(RecordKind.BUILDING_UNIT, slot, it), p + 18 + it * 31) }
    }
    repeat(F.TILE_RECORD_COUNT) { slot ->
      val p = F.TILE_RECORDS_FILE_OFFSET + slot * F.TILE_RECORD_SIZE
      val occupancy = F.OCCUPANCY_RECORDS_FILE_OFFSET + slot * 2
      val trap = F.TRAP_MASK_RECORDS_FILE_OFFSET + slot
      if (same(p, 14) && same(occupancy, 2) && a[trap] == b[trap]) return@repeat
      val id = RecordId(RecordKind.TILE, slot)
      record(id, p, 14) {
        int(0, 2, "Terrain")
        int(2, 2, "Overlay")
        int(4, 2, "Road")
        raw(6, 4, "Unresolved transient +6")
        raw(10, 4, "Unresolved transient +10")
      }
      record(id, occupancy, 2) { int(0, 2, "Occupancy") }
      record(id, trap, 1) { int(0, 1, "Trap mask") }
    }
    return result.map { (id, fields) -> RecordChange(id, fields) }
  }
}
