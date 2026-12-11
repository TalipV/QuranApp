package com.quran.labs.androidquran.ui.listener


interface AudioBarRecitationListener {
  fun onRecitationPressed()
  fun onRecitationLongPressed()
  fun onRecitationTranscriptPressed()
  fun onHideVersesPressed()
  fun onEndRecitationSessionPressed()
  fun onPlayRecitationPressed()
  fun onPauseRecitationPressed()

  /** QuranApp: Rezitationsmodus ein-/ausschalten (unten rechts in der Audioleiste) */
  fun onRecitationModeToggled()

  /** QuranApp: Einstellungen der Erkennung (Knopf in der Rezitationsleiste) */
  fun onRecitationSettingsPressed()

  /** QuranApp: Fehlerhistorie (Knopf in der Rezitationsleiste) */
  fun onRecitationHistoryPressed()
}
