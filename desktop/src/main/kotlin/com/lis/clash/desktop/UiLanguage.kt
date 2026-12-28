package com.lis.clash.desktop

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Only editor-owned labels are localized. Paths, user text and saved field values stay verbatim.
 */
internal enum class UiLanguage(val code: String, val title: String) {
  ENGLISH("en", "English"),
  POLISH("pl", "Polski");

  val alternative
    get() = if (this == ENGLISH) POLISH else ENGLISH

  fun unit(type: Int): String {
    val unit = com.lis.clash.UnitTypes.metadata(type) ?: return text("Unit") + " " + type
    return if (this == POLISH) unit.localizedNames.substringBefore(" / ") else unit.displayName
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

private fun polishMessage(source: String): String {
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
