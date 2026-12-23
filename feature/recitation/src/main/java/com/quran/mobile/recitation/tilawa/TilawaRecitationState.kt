package com.quran.mobile.recitation.tilawa

import com.quran.data.di.AppScope
import com.quran.data.model.SuraAyah
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Gemeinsamer Zustand der laufenden Rezitation – gelesen von den Seiten-Markierungen. */
@SingleIn(AppScope::class)
class TilawaRecitationState @Inject constructor() {

  data class Mistake(
    val ayah: SuraAyah,
    /** 1-basierte Wortposition wie in der App, -1 = ganze Aya */
    val word: Int,
    val kind: String,
  )

  data class Snapshot(
    /** Startpunkt der Sitzung; null = keine Sitzung */
    val sessionStart: SuraAyah? = null,
    val ayah: SuraAyah? = null,
    /** 1-basierte Wortposition des gerade rezitierten Wortes, -1 = unbekannt */
    val word: Int = -1,
    val mistakes: List<Mistake> = emptyList(),
  )

  /** QuranApp: ein gemeldeter Fehler für die Fehlerhistorie (Knopf in der Rezitationsleiste). */
  data class HistoryEntry(
    val ayah: SuraAyah,
    /** 1-basierte Wortposition, -1 = ganze Aya */
    val word: Int,
    /** Fehlerart der Brücke, z. B. „possible_omission“ oder „pron_tafkheem“ */
    val kind: String,
    val wordText: String,
    /** bei Aussprache-Fehlern z. B. „2. Rā (ر) – zu hell gesprochen“, sonst leer */
    val detail: String,
    val atMillis: Long,
    /** Anzahl betroffener Wörter ab [word] */
    val words: Int = 1,
    /** betroffener Buchstabe in [wordText] (Zeichen [hlStart], [hlEnd]), -1 = keiner */
    val hlStart: Int = -1,
    val hlEnd: Int = -1,
  ) {
    /** Betrifft dieser Fehler das Wort [position] (1-basiert, 0 = Aya-Endzeichen) der Aya [at]? */
    fun covers(at: SuraAyah, position: Int): Boolean =
      ayah == at && (word < 0 || position in word until word + words.coerceAtLeast(1))
  }

  private val _flow = MutableStateFlow(Snapshot())
  val flow: StateFlow<Snapshot> = _flow.asStateFlow()

  private val _history = MutableStateFlow<List<HistoryEntry>>(emptyList())

  /** Fehler der aktuellen bzw. letzten Sitzung; bleibt nach dem Beenden erhalten, bis eine neue beginnt. */
  val history: StateFlow<List<HistoryEntry>> = _history.asStateFlow()

  fun startSession(start: SuraAyah) {
    _flow.value = Snapshot(sessionStart = start)
    _history.value = emptyList()
  }

  fun addHistory(entry: HistoryEntry) {
    _history.update { it + entry }
  }

  fun setPosition(ayah: SuraAyah, word: Int) {
    _flow.update { if (it.ayah == ayah && it.word == word) it else it.copy(ayah = ayah, word = word) }
  }

  fun addMistakes(mistakes: List<Mistake>) {
    if (mistakes.isEmpty()) return
    _flow.update { state ->
      val known = state.mistakes.map { it.ayah to it.word }.toSet()
      val fresh = mistakes.filter { (it.ayah to it.word) !in known }
      if (fresh.isEmpty()) state else state.copy(mistakes = state.mistakes + fresh)
    }
  }

  fun clear() {
    _flow.value = Snapshot()
  }
}
