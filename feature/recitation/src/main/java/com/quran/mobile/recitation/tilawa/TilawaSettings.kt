package com.quran.mobile.recitation.tilawa

import android.content.Context

/**
 * QuranApp: Einstellungen der Rezitationserkennung (Einstellungs-Knopf in der Rezitationsleiste).
 *
 * - [tier]: Modell „lite“ (schneller) oder „full“ (genauer); beide sind in der App enthalten.
 * - [correctionMode]: Korrekturmodus (Fehler melden) oder nur mitlesen.
 * - [memorization]: gemeldete Gedächtnisfehler (falsches/fehlendes/zusätzliches Wort, übersprungene Stelle).
 * - [pronunciationEnabled] / [pronunciation]: Aussprache-Modus an/aus und seine gewählten Klassen
 *   (die Auswahl bleibt erhalten, wenn er aus ist). Nur im Korrekturmodus.
 * - [wordVerifier]: Tilawa-v5-Wortprüfer im Aussprache-Modus (prüft jedes Wort nochmals mit dem Audio davor/danach).
 * - [maddEarly]: QuranApp-Ergänzung, Madd schon ab Aufnahmebeginn prüfen (Tilawa allein wartet auf 5 natürliche Madds).
 * - [confirmNextWord]: Gedächtnisfehler beim nächsten Wort melden; sonst nach Tilawas 2,5 s.
 */
class TilawaSettings(context: Context) {

  data class Values(
    val tier: String,
    val correctionMode: Boolean,
    val memorization: Set<String>,
    val pronunciationEnabled: Boolean,
    val pronunciation: Set<String>,
    val wordVerifier: Boolean = true,
    val maddEarly: Boolean = true,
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
    pronunciation = prefs.getStringSet(KEY_PRONUNCIATION, null)?.toSet() ?: PRONUNCIATION_CLASSES.toSet(),
    wordVerifier = prefs.getBoolean(KEY_WORD_VERIFIER, true),
    maddEarly = prefs.getBoolean(KEY_MADD_EARLY, true),
    confirmNextWord = prefs.getBoolean(KEY_CONFIRM_NEXT_WORD, true),
  )

  fun save(values: Values) {
    prefs.edit()
      .putString(KEY_TIER, values.tier)
      .putBoolean(KEY_CORRECTION, values.correctionMode)
      .putStringSet(KEY_MEMORIZATION, values.memorization)
      .putBoolean(KEY_PRON_ENABLED, values.pronunciationEnabled)
      .putStringSet(KEY_PRONUNCIATION, values.pronunciation)
      .putBoolean(KEY_WORD_VERIFIER, values.wordVerifier)
      .putBoolean(KEY_MADD_EARLY, values.maddEarly)
      .putBoolean(KEY_CONFIRM_NEXT_WORD, values.confirmNextWord)
      .apply()
  }

  companion object {
    const val DEFAULT_TIER = "lite"
    val TIERS = listOf("lite", "full")

    /** Reihenfolge = Anzeige im Dialog */
    val MEMORIZATION_CLASSES = listOf("wrong_word", "omitted_word", "added_word", "skipped_passage")

    /** Reihenfolge = Anzeige im Dialog (Tilawa-Klassennamen des Aussprache-Modus) */
    val PRONUNCIATION_CLASSES = listOf(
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
    private const val KEY_WORD_VERIFIER = "wordVerifier"
    private const val KEY_MADD_EARLY = "maddEarly"
    private const val KEY_CONFIRM_NEXT_WORD = "confirmNextWord"
  }
}
