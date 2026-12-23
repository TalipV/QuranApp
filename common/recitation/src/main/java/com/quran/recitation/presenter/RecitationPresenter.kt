package com.quran.recitation.presenter

import android.app.Activity
import com.quran.data.model.SuraAyah
import kotlinx.coroutines.flow.StateFlow

interface RecitationPresenter : Presenter<Activity> {

  override fun bind(what: Activity)
  override fun unbind(what: Activity)

  fun isRecitationEnabled(): Boolean
  fun isRecitationEnabledFlow(): StateFlow<Boolean>
  fun onRequestPermissionsResult(requestCode: Int, grantResults: IntArray)

  fun startOrStopRecitation(startAyah: () -> SuraAyah, showModeSelection: Boolean = false)
  fun endSession()

  /** QuranApp: Einstellungen der Erkennung anzeigen (Knopf in der Rezitationsleiste). */
  fun showSettings() {}

  /** QuranApp: Fehlerhistorie der Rezitation anzeigen (Knopf in der Rezitationsleiste). */
  fun showMistakeHistory() {}

  /** QuranApp: laufende Aufnahme anhalten (Seite verlassen oder App im Hintergrund). */
  fun pauseRecitation() {}

  /**
   * QuranApp: Ein Wort der Seite wurde während einer Rezitation angetippt ([word] 1-basiert, [rawX]/[rawY]
   * Bildschirmkoordinaten; 0 = Aya-Endzeichen, null-Aya = kein Wort getroffen). Liegt dort ein Fehler, zeigt die
   * Rezitation seine Erklärung als Pop-up (erneutes Antippen schließt es). true = Antippen ist erledigt.
   */
  fun onWordTapped(ayah: SuraAyah?, word: Int, rawX: Float, rawY: Float): Boolean = false

}
