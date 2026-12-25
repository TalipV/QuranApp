package com.quran.mobile.recitation.tilawa

import com.quran.data.model.highlight.HighlightType
import com.quran.mobile.recitation.R

/** Eigene Markierungstypen (IDs weit weg von denen der App). */
object TilawaHighlightTypes {
  /** Aktuell rezitierte Aya */
  val AYAH = HighlightType(9_001, R.color.tilawa_ayah, HighlightType.Mode.HIGHLIGHT, isSingle = true,
    nightColorResId = R.color.tilawa_ayah_night)

  /** Aktuell rezitiertes Wort (kräftiger als die Aya-Markierung) */
  val WORD = HighlightType(9_002, R.color.tilawa_word, HighlightType.Mode.HIGHLIGHT, isSingle = true,
    nightColorResId = R.color.tilawa_word_night)

  /** Mögliche Fehler: Wort bzw. Aya wird rot eingefärbt */
  val MISTAKE = HighlightType(9_003, R.color.tilawa_mistake, HighlightType.Mode.COLOR,
    nightColorResId = R.color.tilawa_mistake_night)

  /** Korrekturmodus: in dieser Aufnahme schon gelesene Stellen */
  val RECITED = HighlightType(9_007, R.color.tilawa_recited, HighlightType.Mode.HIGHLIGHT,
    nightColorResId = R.color.tilawa_recited_night)

  /** Fehler, dessen Stelle gerade wiederholt wird (blass rot) */
  val MISTAKE_RETRYING = HighlightType(9_005, R.color.tilawa_mistake_retrying, HighlightType.Mode.COLOR,
    nightColorResId = R.color.tilawa_mistake_retrying_night)

  /** Fehler, der bei der Wiederholung richtig war (grün) */
  val MISTAKE_CORRECTED = HighlightType(9_006, R.color.tilawa_mistake_corrected, HighlightType.Mode.COLOR,
    nightColorResId = R.color.tilawa_mistake_corrected_night)

  /** Hifẓ-Modus: noch nicht rezitierte Ayat ausblenden */
  val HIDDEN = HighlightType(9_004, R.color.tilawa_ayah, HighlightType.Mode.HIDE)

  val all = listOf(AYAH, WORD, RECITED, MISTAKE, MISTAKE_RETRYING, MISTAKE_CORRECTED, HIDDEN)
}
