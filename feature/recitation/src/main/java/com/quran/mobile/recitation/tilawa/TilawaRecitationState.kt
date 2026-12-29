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
    val status: Status = Status.ACTIVE,
    /** Versuch, in dem der (letzte) Fehler gemeldet wurde */
    val attempt: Int = 1,
    /** Wiederholung: Zeitpunkt, zu dem die Rezitation das Wort hinter sich gelassen hat (0 = noch nicht) */
    val passedAt: Long = 0,
  )

  /** QuranApp: Fehler bei Wiederholung der Stelle */
  enum class Status {
    /** Fehler gemeldet (rot) */
    ACTIVE,
    /** Die Stelle wird gerade wiederholt (blass rot), Ergebnis steht noch aus */
    RETRYING,
    /** Bei der Wiederholung kein Fehler mehr (grün) */
    CORRECTED,
  }

  data class Snapshot(
    /** Startpunkt der Sitzung; null = keine Sitzung */
    val sessionStart: SuraAyah? = null,
    val ayah: SuraAyah? = null,
    /** 1-basierte Wortposition des gerade rezitierten Wortes, -1 = unbekannt */
    val word: Int = -1,
    val mistakes: List<Mistake> = emptyList(),
    /**
     * QuranApp: im Korrekturmodus schon gelesene Stellen dieser Aufnahme: je Aya das höchste gelesene Wort
     * ([WHOLE_AYAH] = ganze Aya gelesen). Wird beim Anhalten der Aufnahme gelöscht.
     */
    val recited: Map<SuraAyah, Int> = emptyMap(),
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
    /** Hörausschnitt in [RecitationAudioLog] (Samples), -1 = keiner */
    val clipFrom: Long = -1,
    val clipTo: Long = -1,
    /** Versuch an dieser Stelle (2 = bei der ersten Wiederholung wieder falsch) */
    val attempt: Int = 1,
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

  /** Der Fehler an dieser Stelle (Wort oder ganze Aya), falls einer markiert ist. */
  fun mistakeAt(ayah: SuraAyah, word: Int): Mistake? =
    _flow.value.mistakes.firstOrNull { it.ayah == ayah && (it.word == word || it.word < 0) }

  /**
   * Neue Fehler markieren. War das Wort schon markiert und wird gerade wiederholt (oder war schon korrigiert),
   * wird es wieder rot, mit dem nächsten Versuch.
   */
  fun addMistakes(mistakes: List<Mistake>) {
    if (mistakes.isEmpty()) return
    _flow.update { state ->
      val list = state.mistakes.toMutableList()
      var changed = false
      for (m in mistakes) {
        val i = list.indexOfFirst { it.ayah == m.ayah && it.word == m.word }
        if (i < 0) {
          list += m
          changed = true
        } else if (list[i].status != Status.ACTIVE) {
          list[i] = m.copy(attempt = list[i].attempt + 1)
          changed = true
        }
      }
      if (changed) state.copy(mistakes = list) else state
    }
  }

  /**
   * Die Rezitation ist von [from] zu einer früheren Stelle [to] zurückgegangen: markierte Fehler dazwischen werden
   * „wird wiederholt“ (blass), bis feststeht, ob der neue Versuch stimmt (siehe [onProgress]).
   */
  fun startRetry(to: SuraAyah, toWord: Int, from: SuraAyah, fromWord: Int) {
    _flow.update { state ->
      var changed = false
      val list = state.mistakes.map { m ->
        if (m.status != Status.RETRYING && compare(m.ayah, m.word, to, toWord) >= 0 &&
          compare(m.ayah, m.word, from, fromWord) <= 0
        ) {
          changed = true
          m.copy(status = Status.RETRYING, passedAt = 0)
        } else {
          m
        }
      }
      if (changed) state.copy(mistakes = list) else state
    }
  }

  /**
   * Fortschritt der Rezitation: Ein wiederholtes Wort gilt als richtig, wenn die Rezitation [CONFIRM_WORDS] Wörter
   * (bzw. die Aya) weiter ist und seit dem Weitergehen [CONFIRM_MILLIS] ohne neuen Fehler vergangen sind – so lange
   * braucht die Engine höchstens, um einen Fehler zu bestätigen (Aussprache-Prüfung eines Wortes kommt etwa ein Wort
   * später).
   */
  fun onProgress(ayah: SuraAyah, word: Int, now: Long) {
    _flow.update { state ->
      var changed = false
      val list = state.mistakes.map { m ->
        if (m.status != Status.RETRYING) return@map m
        val beyond = if (m.word < 0) ayah > m.ayah else compare(ayah, word, m.ayah, m.word) > 0
        if (!beyond) return@map m
        val passedAt = if (m.passedAt == 0L) now else m.passedAt
        val farEnough = ayah > m.ayah || (m.word > 0 && word >= m.word + CONFIRM_WORDS)
        val next = when {
          farEnough && now - passedAt >= CONFIRM_MILLIS -> m.copy(status = Status.CORRECTED, passedAt = passedAt)
          passedAt != m.passedAt -> m.copy(passedAt = passedAt)
          else -> m
        }
        if (next !== m) changed = true
        next
      }
      if (changed) state.copy(mistakes = list) else state
    }
  }

  /** Reihenfolge zweier Stellen (Aya, dann Wort; -1 = ganze Aya zählt wie ihr Anfang). */
  private fun compare(a: SuraAyah, aWord: Int, b: SuraAyah, bWord: Int): Int {
    val byAyah = a.compareTo(b)
    return if (byAyah != 0) byAyah else aWord.coerceAtLeast(0).compareTo(bWord.coerceAtLeast(0))
  }

  companion object {
    /** [Snapshot.recited]: ganze Aya gelesen */
    const val WHOLE_AYAH = Int.MAX_VALUE
    private const val CONFIRM_WORDS = 2
    private const val CONFIRM_MILLIS = 3_000L
  }

  /** Gelesen bis Wort [word] der Aya ([ayahDone] = Aya zu Ende gelesen). */
  fun markRecited(ayah: SuraAyah, word: Int, ayahDone: Boolean) {
    _flow.update { state ->
      val before = state.recited[ayah] ?: 0
      val after = if (ayahDone) WHOLE_AYAH else maxOf(before, word)
      if (after == before) state else state.copy(recited = state.recited + (ayah to after))
    }
  }

  /** Aufnahme angehalten: Lese-Verlauf entfernen, Fehlermarkierungen (rot/grün) bleiben. */
  fun clearRecited() {
    _flow.update { if (it.recited.isEmpty()) it else it.copy(recited = emptyMap()) }
  }

  /**
   * Sitzung beendet: Position und Verlauf weg, rote und grüne Fehlermarkierungen bleiben bis zur nächsten Sitzung
   * (eine gerade laufende Wiederholung gilt wieder als Fehler).
   */
  fun endSession() {
    _flow.update { state ->
      Snapshot(mistakes = state.mistakes.map {
        if (it.status == Status.RETRYING) it.copy(status = Status.ACTIVE, passedAt = 0) else it
      })
    }
  }

  fun clear() {
    _flow.value = Snapshot()
  }
}
