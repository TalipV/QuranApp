package com.quran.labs.androidquran.quranapp

import android.content.Context
import timber.log.Timber

/**
 * QuranApp: Wortanzahl je Aya (aus der Tilawa-Referenz, `assets/recitation/word-counts.txt`, erzeugt von
 * recitation-web/build.mjs). Stimmt bei allen 6.236 Ayat mit der Wortzählung der Mushaf-Seiten überein.
 *
 * Damit erkennt [com.quran.labs.androidquran.data.AyahInfoDatabaseHandler], ob die letzte Glyphe einer Aya
 * das Aya-Endzeichen oder das letzte Wort ist – sonst bliebe die Wort-Markierung der Rezitation beim
 * vorletzten Wort stehen.
 */
object AyahWordCounts {

  private const val ASSET = "recitation/word-counts.txt"

  @Volatile
  private var counts: List<IntArray>? = null

  /** Einmal mit dem App-Kontext laden (günstig, ~16 KB). */
  @JvmStatic
  fun init(context: Context) {
    if (counts != null) return
    counts = try {
      context.applicationContext.assets.open(ASSET).bufferedReader().useLines { lines ->
        lines.filter { it.isNotBlank() }
          .map { line -> line.split(',').map { it.trim().toInt() }.toIntArray() }
          .toList()
      }
    } catch (e: Exception) {
      Timber.w(e, "Wortanzahlen nicht verfügbar")
      emptyList()
    }
  }

  /** Wortanzahl der Aya, 0 wenn unbekannt. */
  @JvmStatic
  fun count(sura: Int, ayah: Int): Int = counts?.getOrNull(sura - 1)?.getOrNull(ayah - 1) ?: 0
}
