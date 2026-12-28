package com.lis.clash.desktop

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.lis.clash.editor.EntitySnapshot
import com.lis.clash.editor.RecordKind

/**
 * Only editor-owned labels are localized. Paths, user text and saved field values stay verbatim.
 */
internal enum class UiLanguage(val code: String, val title: String) {
  ENGLISH("en", "English"),
  POLISH("pl", "Polski");

  val alternative
    get() = if (this == ENGLISH) POLISH else ENGLISH

  fun tileCount(count: Int): String =
    when {
      this == ENGLISH -> if (count == 1) "1 tile" else "$count tiles"
      count == 1 -> "1 pole"
      count % 10 in 2..4 && count % 100 !in 12..14 -> "$count pola"
      else -> "$count pól"
    }

  fun unit(type: Int): String {
    val unit = com.lis.clash.UnitTypes.metadata(type) ?: return text("Unit") + " " + type
    return if (this == POLISH) unit.localizedNames.substringBefore(" / ") else unit.displayName
  }

  fun entityName(entity: EntitySnapshot): String =
    when {
      entity.name.isBlank() -> text(recordLabel(entity.id))
      entity.id.kind == RecordKind.ARMY -> text(entity.name)
      else -> entity.name
    }

  fun text(label: String): String {
    if (this == ENGLISH || label.isEmpty()) return label
    return polish[label] ?: polishMessage(label)
  }

  companion object {
    fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: ENGLISH

    internal val polish by lazy {
      val resource = requireNotNull(UiLanguage::class.java.getResourceAsStream("pl.tsv"))
      val entries = mutableMapOf<String, String>()
      resource.bufferedReader(Charsets.UTF_8).useLines { lines ->
        lines.filter(String::isNotBlank).forEach { line ->
          val (key, value) = line.split('\t', limit = 2)
          check(key.isNotBlank() && value.isNotBlank() && entries.put(key, value) == null)
        }
      }
      entries.toMap()
    }
  }
}

private val record =
  Regex("""(Army|Building|Player|Tile) (#?[0-9]+(?:, ?[0-9]+)?)(?: · Unit ([0-9]+))?""")

private val number = Regex("""-?[0-9]+""")
private val placeholder = Regex("""\{([1-9][0-9]*)\}""")
private val propertyChange =
  Regex(
    """Edit (save|options|player|tile|army|building|army unit|building unit) (#[0-9]+(?:\.[0-9]+)?) · ([a-zA-Z0-9]+)""",
  )

/** Translate known messages as a whole. Preserve every numeric argument, including slot IDs. */
private fun polishNumbers(source: String): String? {
  if (source.none { it in '0'..'9' }) return null
  val values = mutableListOf<String>()
  val key =
    number.replace(source) { value ->
      values += value.value
      "{${values.size}}"
    }
  val translated = UiLanguage.polish[key] ?: return null
  return placeholder.replace(translated) { value ->
    values.getOrNull(value.groupValues[1].toInt() - 1) ?: value.value
  }
}

private val placementHint = Regex("""Place (.+) · Click to place, Esc to finish""")
private val placedAt = Regex("""Placed (.+) at ([0-9]+,[0-9]+) · Esc to finish""")

private fun polishStamp(name: String): String {
  val unit = (0..34).firstOrNull { com.lis.clash.UnitTypes.metadata(it)?.displayName == name }
  return if (unit != null) UiLanguage.POLISH.unit(unit) else UiLanguage.polish[name] ?: name
}

private fun polishMessage(source: String): String {
  placementHint.matchEntire(source)?.let {
    return "Wstaw · ${polishStamp(it.groupValues[1])} · Kliknij na mapie, Esc kończy wstawianie"
  }
  placedAt.matchEntire(source)?.let {
    val (name, where) = it.destructured
    return "Wstawiono · ${polishStamp(name)} · pole $where · Esc kończy wstawianie"
  }
  polishNumbers(source)?.let {
    return it
  }
  propertyChange.matchEntire(source)?.let {
    val (kind, slot, field) = it.destructured
    val entity =
      if (kind == "save") "Zapis"
      else UiLanguage.POLISH.text(kind.replaceFirstChar { it.uppercase() })
    val name = UiLanguage.POLISH.text(propertyLabel(field))
    return "Edytowano · $entity $slot · $name"
  }
  record.matchEntire(source)?.let {
    val (kind, slot, unit) = it.destructured
    return UiLanguage.POLISH.text(kind) +
      " " +
      slot +
      if (unit.isEmpty()) "" else " · Jednostka $unit"
  }
  return when {
    source.startsWith("Configure player ") ->
      "Ustawienia gracza " + source.substringAfter("Configure player ")
    source.startsWith("Move Army #") || source.startsWith("Move Building #") ->
      "Przenieś · " + polishMessage(source.substringAfter("Move "))
    source.startsWith("Clone Army #") || source.startsWith("Clone Building #") ->
      "Klonuj · " + polishMessage(source.substringAfter("Clone "))
    source.startsWith("Delete Army #") || source.startsWith("Delete Building #") ->
      "Usuń · " +
        polishMessage(source.substringAfter("Delete ").removeSuffix("?")) +
        (if (source.endsWith("?")) "?" else "")
    source.startsWith("History · ") ->
      "Historia · " + UiLanguage.POLISH.text(source.substringAfter(" · "))
    source.startsWith("Choose encoding · ") -> "Zmiana kodowania · " + source.substringAfter(" · ")
    source.startsWith("Malformed FAC: ") ->
      "Błędny plik FAC · " + UiLanguage.POLISH.text(source.substringAfter(": "))
    source.endsWith(" updated") ->
      "Zmieniono · " + UiLanguage.POLISH.text(source.removeSuffix(" updated"))
    source.startsWith("Opening ") -> "Otwieranie " + source.removePrefix("Opening ")
    source.startsWith("Opened ") -> "Otwarto " + source.removePrefix("Opened ")
    source.startsWith("Project saved · ") -> "Projekt zapisany · " + source.substringAfter(" · ")
    source.startsWith("Last export · ") -> "Ostatni eksport · " + source.substringAfter(" · ")
    source.startsWith("Unable to list drafts · ") ->
      "Nie można odczytać listy szkiców · " + source.substringAfter(" · ")
    source.startsWith("Recovery failed · ") ->
      "Błąd kopii awaryjnej · " + source.substringAfter(" · ")
    source.startsWith("Unable to close the recovery file · ") ->
      "Nie można zamknąć pliku kopii awaryjnej · " + source.substringAfter(" · ")
    else -> source
  }
}

internal val LocalLanguage = staticCompositionLocalOf { UiLanguage.ENGLISH }

@Composable internal fun tr(label: String) = LocalLanguage.current.text(label)

internal fun EditorState.switchLanguage(actions: EditorActions) {
  language = language.alternative
  actions.rememberLanguage(language.code)
}

@Composable
internal fun LanguageToggle(state: EditorState, actions: EditorActions) {
  TextButton({ state.switchLanguage(actions) }) { Text(state.language.alternative.title) }
}
