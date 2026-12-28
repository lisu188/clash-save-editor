package com.lis.clash.desktop

import com.lis.clash.editor.*
import kotlin.test.*

class UiLanguageTest {
  @Test
  fun brushCountsUseTheCorrectTileFormInBothLanguages() {
    assertEquals("1 tile", UiLanguage.ENGLISH.tileCount(1))
    assertEquals("21 tiles", UiLanguage.ENGLISH.tileCount(21))
    assertEquals("1 pole", UiLanguage.POLISH.tileCount(1))
    for (n in listOf(2, 3, 4, 22, 124)) assertEquals("$n pola", UiLanguage.POLISH.tileCount(n))
    for (n in listOf(0, 5, 12, 14, 21, 112, 10000)) assertEquals(
      "$n pól",
      UiLanguage.POLISH.tileCount(n),
    )
  }

  @Test
  fun translatedLabelsLeaveSavedNamesAndCoordinatesIntact() {
    val pl = UiLanguage.POLISH
    val army = EntitySnapshot(RecordId(RecordKind.ARMY, 8), "Army 8", 0, 0, 0, 0, emptyList())
    assertEquals("Armia 8", pl.entityName(army))
    assertEquals("Army 8", pl.entityName(army.copy(id = RecordId(RecordKind.BUILDING, 8))))
    val unit = PlacementStamp(0, true, 1)
    assertTrue(pl.unit(1) in pl.text("Place ${unit.name} · Click to place, Esc to finish"))
    assertTrue("Twierdza · pole 24,42" in pl.text("Placed Fortress at 24,42 · Esc to finish"))
  }

  @Test
  fun everyNumberedMessagePreservesAllArguments() {
    val placeholder = Regex("""\{([0-9]+)\}""")
    fun slots(source: String) = placeholder.findAll(source).map { it.value }.sorted().toList()
    for ((english, polish) in UiLanguage.polish) {
      assertEquals(slots(english), slots(polish), english)
      if (!english.contains("{1}")) continue
      fun sample(source: String) =
        placeholder.replace(source) { (100 + it.groupValues[1].toInt()).toString() }
      assertEquals(sample(polish), UiLanguage.POLISH.text(sample(english)), english)
      assertEquals(sample(english), UiLanguage.ENGLISH.text(sample(english)))
    }
  }

  @Test
  fun diagnosticNumbersAndEditedPropertyNamesTranslateWithoutChangingLiteralValues() {
    val pl = UiLanguage.POLISH
    assertEquals(
      "Pole 17,68 ma kod zajętości 65535. Rozmieszczenie obiektów wskazuje 32771",
      pl.text("Occupancy at 17,68 is 65535, expected 32771 from footprints"),
    )
    assertEquals(
      "Edytowano · Jednostka armii #11.0 · Zdrowie (%)",
      pl.text("Edit army unit #11.0 · currentHealthPercent"),
    )
    assertEquals("Historia · Dodanie armii na polu 35,6", pl.text("History · Place army at 35,6"))
    assertEquals("Otwarto Winter 2026.dat", pl.text("Opened Winter 2026.dat"))
    assertEquals("Winter 2026.dat", pl.text("Winter 2026.dat"))
    assertEquals("123", pl.text("123"))
  }
}
