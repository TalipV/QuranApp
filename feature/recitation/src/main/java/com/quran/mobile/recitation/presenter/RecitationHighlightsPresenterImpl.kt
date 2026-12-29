package com.quran.mobile.recitation.presenter

import com.quran.data.core.QuranInfo
import com.quran.data.di.QuranPageScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.highlight.HighlightInfo
import com.quran.mobile.recitation.tilawa.TilawaHighlightTypes
import com.quran.mobile.recitation.tilawa.TilawaRecitationState
import com.quran.recitation.events.RecitationModePresenter
import com.quran.recitation.presenter.RecitationHighlightsPresenter
import com.quran.recitation.presenter.RecitationHighlightsPresenter.HighlightAction
import com.quran.recitation.presenter.RecitationHighlightsPresenter.RecitationPage
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/** Überträgt den Tilawa-Zustand (Aya, Wort, Fehler, Ausblenden) auf die sichtbaren Seiten. */
@QuranPageScope
class RecitationHighlightsPresenterImpl @Inject constructor(
  private val quranInfo: QuranInfo,
  private val state: TilawaRecitationState,
  private val modePresenter: RecitationModePresenter,
) : RecitationHighlightsPresenter {

  private var page: RecitationPage? = null
  private var scope: CoroutineScope? = null

  override fun bind(what: RecitationPage) {
    scope?.cancel()
    page = what
    scope = MainScope().also { scope ->
      combine(state.flow, modePresenter.hideAyahsFlow) { snapshot, hide -> snapshot to hide }
        .onEach { (snapshot, hide) -> apply(snapshot, hide) }
        .launchIn(scope)
    }
  }

  override fun unbind(what: RecitationPage) {
    if (page === what) {
      scope?.cancel()
      scope = null
      page = null
    }
  }

  override fun refresh() {
    apply(state.flow.value, modePresenter.hideAyahsFlow.value)
  }

  private fun apply(snapshot: TilawaRecitationState.Snapshot, hideUpcoming: Boolean) {
    val page = page ?: return
    val actions = buildList {
      TilawaHighlightTypes.all.forEach { add(HighlightAction.UnhighlightAll(it)) }

      // QuranApp: nur das gerade rezitierte Wort markieren, nicht mehr die ganze Aya (Wunsch des Inhabers)
      snapshot.ayah?.let { ayah ->
        if (snapshot.word > 0) {
          add(HighlightAction.Highlight(
            HighlightInfo(ayah.sura, ayah.ayah, snapshot.word, TilawaHighlightTypes.WORD, false)
          ))
        }
      }

      // QuranApp: Lese-Verlauf (Korrekturmodus): ganze Ayat in einem Stück, die angefangene Wort für Wort
      snapshot.recited.forEach { (ayah, upTo) ->
        if (upTo == TilawaRecitationState.WHOLE_AYAH) {
          add(HighlightAction.Highlight(HighlightInfo(ayah.sura, ayah.ayah, -1, TilawaHighlightTypes.RECITED, false)))
        } else {
          for (word in 1..upTo) {
            add(HighlightAction.Highlight(HighlightInfo(ayah.sura, ayah.ayah, word, TilawaHighlightTypes.RECITED, false)))
          }
        }
      }

      snapshot.mistakes.forEach { mistake ->
        val type = when (mistake.status) {
          TilawaRecitationState.Status.ACTIVE -> TilawaHighlightTypes.MISTAKE
          TilawaRecitationState.Status.RETRYING -> TilawaHighlightTypes.MISTAKE_RETRYING
          TilawaRecitationState.Status.CORRECTED -> TilawaHighlightTypes.MISTAKE_CORRECTED
        }
        add(HighlightAction.Highlight(HighlightInfo(mistake.ayah.sura, mistake.ayah.ayah, mistake.word, type, false)))
      }

      // Ausblenden nur während einer Sitzung, sonst bliebe die Seite leer.
      // QuranApp: die laufende Aya wird Wort für Wort aufgedeckt (bis zum gerade rezitierten Wort), nicht mehr
      // als Ganzes, sobald sie erkannt ist; solange kein Wort erkannt ist, bleibt sie ganz verdeckt.
      val sessionStart = snapshot.sessionStart
      if (hideUpcoming && sessionStart != null) {
        val current = snapshot.ayah
        val lastRevealed = if (current != null) previous(current) else previous(sessionStart)
        page.pageNumbers.forEach { pageNumber ->
          upcomingAyahsOnPage(pageNumber, lastRevealed).forEach { ayah ->
            if (ayah == current && snapshot.word > 0) {
              // Wort-Angabe beim Verdecken = ab diesem Wort bis zum Aya-Ende (HighlightsDrawer)
              val next = snapshot.word + 1
              add(HighlightAction.Highlight(HighlightInfo(ayah.sura, ayah.ayah, next, TilawaHighlightTypes.HIDDEN, false)))
            } else {
              add(HighlightAction.Highlight(HighlightInfo(ayah.sura, ayah.ayah, -1, TilawaHighlightTypes.HIDDEN, false)))
            }
          }
        }
      }
    }
    page.applyHighlights(actions)
  }

  /** Alle Ayat der Seite, die nach [lastRecited] kommen (alle, wenn noch nichts erkannt). */
  private fun upcomingAyahsOnPage(pageNumber: Int, lastRecited: SuraAyah?): List<SuraAyah> {
    val bounds = quranInfo.getPageBounds(pageNumber)
    val start = SuraAyah(bounds[0], bounds[1])
    val end = SuraAyah(bounds[2], bounds[3])
    val result = mutableListOf<SuraAyah>()
    var current = start
    while (current <= end) {
      if (lastRecited == null || current > lastRecited) result.add(current)
      current = next(current) ?: break
    }
    return result
  }

  private fun next(ayah: SuraAyah): SuraAyah? = when {
    ayah.ayah < quranInfo.getNumberOfAyahs(ayah.sura) -> SuraAyah(ayah.sura, ayah.ayah + 1)
    ayah.sura < 114 -> SuraAyah(ayah.sura + 1, 1)
    else -> null
  }

  private fun previous(ayah: SuraAyah): SuraAyah? = when {
    ayah.ayah > 1 -> SuraAyah(ayah.sura, ayah.ayah - 1)
    ayah.sura > 1 -> SuraAyah(ayah.sura - 1, quranInfo.getNumberOfAyahs(ayah.sura - 1))
    else -> null
  }
}
