package com.quran.mobile.recitation.tilawa

import android.content.Context

/**
 * QuranApp: Einstellungen der Rezitationserkennung (Einstellungs-Knopf in der Rezitationsleiste).
 *
 * - [tier]: Modellstufe; Tilawa v6 gibt es nur als „lite“ (frühere Wahl „full“ wird zu „lite“).
 * - [correctionMode]: Korrekturmodus (Fehler melden) oder nur mitlesen.
 * - [memorization]: gemeldete Gedächtnisfehler (falsches/fehlendes/zusätzliches Wort, übersprungene Stelle).
 * - [pronunciationEnabled] / [pronunciation]: Aussprache-Modus an/aus und seine gewählten Klassen
 *   (die Auswahl bleibt erhalten, wenn er aus ist). Nur im Korrekturmodus.
 * - [confirmNextWord]: Gedächtnisfehler beim nächsten Wort melden; sonst nach Tilawas 2,5 s.
 */
class TilawaSettings(context: Context) {

  data class Values(
    val tier: String,
    val correctionMode: Boolean,
    val memorization: Set<String>,
    val pronunciationEnabled: Boolean,
    val pronunciation: Set<String>,
    val confirmNextWord: Boolean = true,
  ) {
    /** An die Engine: gewählte Aussprache-Klassen, leer wenn der Aussprache-Modus aus ist. */
    val activePronunciation: Set<String> get() = if (pronunciationEnabled) pronunciation else emptySet()
  }

  private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

  fun load(): Values = Values(
    tier = prefs.getString(KEY_TIER, null)?.takeIf { it in TIERS } ?: DEFAULT_TIER,
    correctionMode = prefs.getBoolean(KEY_CORRECTION, true),
    memorization = prefs.getStringSet(KEY_MEMORIZATION, null)?.toSet() ?: MEMORIZATION_CLASSES.toSet(),
    pronunciationEnabled = prefs.getBoolean(KEY_PRON_ENABLED, true),
    pronunciation = loadPronunciation(),
    confirmNextWord = prefs.getBoolean(KEY_CONFIRM_NEXT_WORD, true),
  )

  fun save(values: Values) {
    prefs.edit()
      .putString(KEY_TIER, values.tier)
      .putBoolean(KEY_CORRECTION, values.correctionMode)
      .putStringSet(KEY_MEMORIZATION, values.memorization)
      .putBoolean(KEY_PRON_ENABLED, values.pronunciationEnabled)
      .putStringSet(KEY_PRONUNCIATION, values.pronunciation)
      .putStringSet(KEY_PRON_KNOWN, PRONUNCIATION_CLASSES.toSet())
      .putBoolean(KEY_CONFIRM_NEXT_WORD, values.confirmNextWord)
      .apply()
  }

  /** Gespeicherte Auswahl; Klassen, die es beim Speichern noch nicht gab (neue Tilawa-Version), sind an. */
  private fun loadPronunciation(): Set<String> {
    val saved = prefs.getStringSet(KEY_PRONUNCIATION, null)?.toSet() ?: return PRONUNCIATION_CLASSES.toSet()
    val known = prefs.getStringSet(KEY_PRON_KNOWN, null)?.toSet() ?: OLD_PRONUNCIATION_CLASSES
    return (saved + PRONUNCIATION_CLASSES.filter { it !in known }).filter { it in PRONUNCIATION_CLASSES }.toSet()
  }

  companion object {
    const val DEFAULT_TIER = "lite"
    val TIERS = listOf("lite")

    /** Reihenfolge = Anzeige im Dialog */
    val MEMORIZATION_CLASSES = listOf("wrong_word", "omitted_word", "added_word", "skipped_passage")

    /** Reihenfolge = Anzeige im Dialog (Tilawa-Klassennamen des Aussprache-Modus) */
    val PRONUNCIATION_CLASSES = listOf(
      "short_vowel", "long_vowel", "vowel_length", "missing_shadda", "madd_natural", "ghunna", "qalqalah", "tafkheem",
      "consonant_h_ha", "consonant_ain_hamza", "consonant_sad_sin", "consonant_dad_dal",
      "consonant_ta_ta", "consonant_qaf_kaf", "consonant_dhal_zay", "consonant_tha_sin",
      "consonant_zha_dhal", "consonant_kha_ha", "consonant_shin_sin", "consonant_other",
    )

    /** Klassen bis 0.23 (Tilawa 2.x), für Einstellungen, die vor der Merkliste gespeichert wurden */
    private val OLD_PRONUNCIATION_CLASSES = setOf(
      "short_vowel", "missing_shadda", "madd_natural", "ghunna", "qalqalah", "tafkheem",
      "consonant_h_ha", "consonant_ain_hamza", "consonant_sad_sin", "consonant_dad_dal",
      "consonant_ta_ta", "consonant_qaf_kaf", "consonant_dhal_zay", "consonant_tha_sin",
    )

    private const val PREFS = "quranapp_tilawa_settings"
    private const val KEY_TIER = "tier"
    private const val KEY_CORRECTION = "correctionMode"
    private const val KEY_MEMORIZATION = "memorization"
    private const val KEY_PRONUNCIATION = "pronunciation"
    private const val KEY_PRON_ENABLED = "pronunciationEnabled"
    private const val KEY_PRON_KNOWN = "pronunciationKnown"
    private const val KEY_CONFIRM_NEXT_WORD = "confirmNextWord"
  }
}
