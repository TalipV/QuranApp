package com.quran.mobile.recitation.presenter

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.quran.data.core.QuranInfo
import com.quran.data.di.QuranScope
import com.quran.data.model.SuraAyah
import com.quran.mobile.recitation.R
import com.quran.mobile.recitation.tilawa.TilawaEngine
import com.quran.mobile.recitation.tilawa.TilawaEngineHolder
import com.quran.mobile.recitation.tilawa.MistakePopup
import com.quran.mobile.recitation.tilawa.MistakeHistoryDialog
import com.quran.mobile.recitation.tilawa.RecitationAudioLog
import com.quran.mobile.recitation.tilawa.RecitationClipPlayer
import com.quran.mobile.recitation.tilawa.TilawaRecitationState
import com.quran.mobile.recitation.tilawa.TilawaSettings
import com.quran.mobile.recitation.tilawa.TilawaSettingsDialog
import com.quran.recitation.common.Recitation
import com.quran.recitation.common.RecitationSession
import com.quran.recitation.common.RecitedAyah
import com.quran.recitation.common.RecitedSection
import com.quran.recitation.events.RecitationEventPresenter
import com.quran.recitation.events.RecitationModePresenter
import com.quran.recitation.presenter.RecitationPresenter
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber

/**
 * Live-Rezitation mit Tilawa im eigenen Rezitationsmodus des Lesers.
 *
 * Der Modus wird über die Audioleiste (unten rechts) ein- und ausgeschaltet. Beim Einschalten
 * wird das Modell vorgeladen; das Mikrofon startet/pausiert, die Leiste zeigt den Zustand.
 * Aya und Wort werden markiert, mögliche Fehler rot eingefärbt, die Seite blättert mit.
 * Langes Drücken auf das Mikrofon schaltet die Fehlererkennung an/aus.
 */
@QuranScope
class RecitationPresenterImpl @Inject constructor(
  private val quranInfo: QuranInfo,
  private val recitationEventPresenter: RecitationEventPresenter,
  private val modePresenter: RecitationModePresenter,
  private val engineHolder: TilawaEngineHolder,
  private val state: TilawaRecitationState,
) : RecitationPresenter, TilawaEngine.Listener {

  private var activity: Activity? = null
  private var scope: CoroutineScope? = null
  private var pendingStart: SuraAyah? = null
  /** Fortsetzen einer laufenden Sitzung: Stelle frisch erkennen statt erzwingen. */
  private var pendingRelocate = false
  private var session: TilawaSession? = null
  private var correctionMode = true
  /** QuranApp: Beginn der laufenden Aufnahme in [RecitationAudioLog] (Samples) */
  private var segmentStart = 0L

  /** Aya, zu deren Folgeseite schon geblättert wurde (Ende der letzten Aya einer Seite). */
  private var turnedPageAfter: SuraAyah? = null

  override fun bind(what: Activity) {
    activity = what
    correctionMode = TilawaSettings(what).load().correctionMode
    engineHolder.addListener(this)
    if (modePresenter.isModeActive()) engineHolder.obtain(what)

    scope?.cancel()
    scope = MainScope().also { scope ->
      modePresenter.modeFlow
        .drop(1)
        .onEach { active -> if (active) onModeEntered() else endSession() }
        .launchIn(scope)
    }

    // „Stelle per Rezitation finden“ (Startseite) hat hierher gesprungen: direkt weiter mitverfolgen.
    // Die Mikrofon-Berechtigung hat der Finder schon eingeholt.
    modePresenter.consumeAutoStart()?.let { ayah ->
      if (!modePresenter.isModeActive()) modePresenter.setMode(true)
      if (ContextCompat.checkSelfPermission(what, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
      ) {
        start(ayah)
      }
    }
  }

  override fun unbind(what: Activity) {
    if (activity !== what) return
    endSession()
    scope?.cancel()
    scope = null
    engineHolder.removeListener(this)
    engineHolder.detach(what)
    activity = null
  }

  /** Die Schnittstellen bleiben immer gebunden; sichtbar wird alles nur im Rezitationsmodus. */
  override fun isRecitationEnabled(): Boolean = true

  override fun isRecitationEnabledFlow(): StateFlow<Boolean> = modePresenter.modeFlow

  override fun onRequestPermissionsResult(requestCode: Int, grantResults: IntArray) {
    if (requestCode != REQUEST_RECORD_AUDIO) return
    val start = pendingStart
    pendingStart = null
    if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED && start != null) {
      start(start)
    } else {
      toast(R.string.tilawa_permission_denied)
    }
  }

  override fun startOrStopRecitation(startAyah: () -> SuraAyah, showModeSelection: Boolean) {
    if (!modePresenter.isModeActive()) modePresenter.setMode(true)

    if (showModeSelection) {
      correctionMode = !correctionMode
      activity?.let { act ->
        val settings = TilawaSettings(act)
        settings.save(settings.load().copy(correctionMode = correctionMode))
      }
      toast(if (correctionMode) R.string.tilawa_mode_correction else R.string.tilawa_mode_tracking)
      if (!recitationEventPresenter.isListening()) return
      pauseListening()
    }

    if (recitationEventPresenter.isListening()) {
      pauseListening()
      return
    }

    val activity = activity ?: return
    val ayah = session?.currentAyah() ?: startAyah()
    if (ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) !=
      PackageManager.PERMISSION_GRANTED
    ) {
      pendingStart = ayah
      ActivityCompat.requestPermissions(activity, arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_RECORD_AUDIO)
      return
    }
    start(ayah)
  }

  /**
   * Beim Verlassen der Seite oder wenn die App in den Hintergrund geht: die Aufnahme pausieren,
   * die Sitzung bleibt erhalten. Ein offener Berechtigungsdialog (pausiert die Activity ebenfalls)
   * bleibt unberührt, weil dann noch nicht aufgenommen wird.
   */
  override fun pauseRecitation() {
    if (recitationEventPresenter.isListening()) pauseListening()
  }

  override fun endSession() {
    MistakePopup.dismiss()
    pendingStart = null
    turnedPageAfter = null
    if (recitationEventPresenter.isListening()) engineHolder.current()?.stopRecording(flush = false)
    keepScreenOn(false)
    session = null
    state.endSession()
    recitationEventPresenter.onListeningStateChange(false)
    recitationEventPresenter.onRecitationSessionChange(null)
  }

  private fun onModeEntered() {
    activity?.let { engineHolder.obtain(it) }
  }

  private fun start(ayah: SuraAyah) {
    val activity = activity ?: return
    // Nach einer Pause kann man an anderer Stelle weitermachen (z. B. schon in der nächsten
    // Aya): die letzte Aya ist dann nur ein Hinweis, nicht die erzwungene Startposition.
    val relocate = session != null
    if (session == null) {
      session = TilawaSession(ayah)
      state.startSession(ayah)
      RecitationClipPlayer.stop()
      RecitationAudioLog.reset(activity)
      recitationEventPresenter.onRecitationSessionChange(session)
    }
    recitationEventPresenter.onListeningStateChange(true)

    val engine = engineHolder.obtain(activity)
    if (engineHolder.isReady) {
      beginRecording(engine, ayah, relocate)
    } else {
      // startet automatisch, sobald die Erkennung bereit ist (Fortschritt in der Leiste)
      pendingStart = ayah
      pendingRelocate = relocate
    }
  }

  /**
   * QuranApp: Einstellungen der Erkennung (Knopf in der Rezitationsleiste). Nach dem Speichern läuft
   * eine laufende Aufnahme mit den neuen Einstellungen weiter; ein Modellwechsel lädt die Engine neu.
   */
  override fun showSettings() {
    val activity = activity ?: return
    val settings = TilawaSettings(activity)
    val before = settings.load()
    TilawaSettingsDialog.show(activity, before) { values ->
      settings.save(values)
      correctionMode = values.correctionMode
      val resumeAt = if (recitationEventPresenter.isListening()) session?.currentAyah() else null
      if (resumeAt != null) pauseListening()
      val tierChanged = values.tier != before.tier
      // obtain() erzeugt die Engine mit der neuen Stufe neu; start() wartet dann, bis sie bereit ist
      if (tierChanged && modePresenter.isModeActive()) engineHolder.obtain(activity)
      if (resumeAt != null) start(resumeAt)
      toast(if (tierChanged) R.string.tilawa_settings_reloading else R.string.tilawa_settings_saved)
    }
  }

  @Suppress("MissingPermission") // wird in startOrStopRecitation geprüft
  private fun beginRecording(engine: TilawaEngine, ayah: SuraAyah, relocate: Boolean) {
    modePresenter.onBacklog(0f)
    val settings = activity?.let { TilawaSettings(it).load() }
    val config = JSONObject()
      .put("mode", if (correctionMode) "correction" else "tracking")
      .put("autoContinue", true)
      .put("strictOmissions", correctionMode)
      .put("relocate", relocate)
      // QuranApp-Einstellungen: gemeldete Gedächtnisfehler und Aussprache-Modus (nur Korrekturmodus)
      .put("memorization", JSONArray((settings?.memorization ?: TilawaSettings.MEMORIZATION_CLASSES).toList()))
      .put(
        "pronunciation",
        JSONArray(if (correctionMode) (settings?.activePronunciation ?: emptySet()).toList() else emptyList<String>())
      )
      .put("confirm", if (settings?.confirmNextWord == false) "delay" else "next-word")
      .put(
        "expected", JSONObject()
          .put("surah", ayah.sura)
          .put("ayah", ayah.ayah)
          .put("ayahEnd", quranInfo.getNumberOfAyahs(ayah.sura))
      )
    // QuranApp: Audio mitschreiben; die Zeiten der Erkennung zählen ab dieser Aufnahme (Beginn in der Datei merken)
    segmentStart = RecitationAudioLog.position()
    engine.startRecording(config.toString(), keepAudio = true)
    if (engine.recording) {
      keepScreenOn(true)
    } else {
      recitationEventPresenter.onListeningStateChange(false)
    }
  }

  private fun pauseListening() {
    pendingStart = null
    state.clearRecited()
    engineHolder.current()?.stopRecording()
    keepScreenOn(false)
    recitationEventPresenter.onListeningStateChange(false)
  }

  // TilawaEngine.Listener (über TilawaEngineHolder)

  override fun onTilawaMessage(message: JSONObject) {
    when (message.optString("type")) {
      "ready" -> {
        val start = pendingStart
        pendingStart = null
        val engine = engineHolder.current()
        if (start != null && engine != null && recitationEventPresenter.isListening()) {
          beginRecording(engine, start, pendingRelocate)
        }
      }
      "event" -> onTilawaEvent(message.getJSONObject("event"))
      "error" -> {
        val error = message.optString("message")
        Timber.e("Tilawa: %s", error)
        if (engineHolder.isReady && session != null) {
          activity?.let {
            Toast.makeText(it, it.getString(R.string.tilawa_error, error.lineSequence().first()), Toast.LENGTH_LONG).show()
          }
        }
      }
    }
  }

  private fun onTilawaEvent(event: JSONObject) {
    if (session == null) return
    when (event.optString("type")) {
      "word_progress" -> {
        val ayah = SuraAyah(event.getInt("surah"), event.getInt("ayah"))
        val word = event.getInt("word_index") + 1
        onPosition(ayah, word)
        val total = event.optInt("total_words", 0)
        // QuranApp: gelesene Stellen im Korrekturmodus einfärben (nur während der Aufnahme)
        if (correctionMode && recitationEventPresenter.isListening()) {
          state.markRecited(ayah, word, total > 0 && word >= total)
        }
        if (total > 0 && word >= total) onAyahEndReached(ayah)
      }
      "verse_match" -> {
        val ayah = SuraAyah(event.getInt("surah"), event.getInt("ayah"))
        if (state.flow.value.ayah != ayah) onPosition(ayah, -1)
      }
      "correction" -> {
        val correctionState = event.optJSONObject("state") ?: return
        if (correctionState.optString("phase") == "error") {
          correctionState.optJSONObject("issue")?.let { onIssue(it) }
        }
      }
      "correction_note" -> event.optJSONObject("issue")?.let { onIssue(it) }
    }
  }

  private fun onPosition(ayah: SuraAyah, word: Int) {
    val before = state.flow.value
    val changedAyah = before.ayah != ayah
    // QuranApp: zurück zu einer früheren Stelle → markierte Fehler dort gelten als „wird wiederholt“
    val previous = before.ayah
    if (word > 0 && previous != null && before.word > 0 &&
      (ayah < previous || (ayah == previous && word < before.word))
    ) {
      state.startRetry(ayah, word, previous, before.word)
    }
    state.setPosition(ayah, word)
    if (word > 0) state.onProgress(ayah, word, System.currentTimeMillis())
    if (changedAyah) {
      session?.onAyah(ayah)
      // blättert automatisch zur Seite der aktuellen Aya
      recitationEventPresenter.onRecitationChange(ayah)
    }
  }

  /**
   * Letztes Wort einer Aya erreicht: liegt die nächste Aya auf einer anderen Seite,
   * schon jetzt umblättern (nicht erst, wenn die nächste Aya erkannt ist).
   */
  private fun onAyahEndReached(ayah: SuraAyah) {
    if (turnedPageAfter == ayah) return
    val next = when {
      ayah.ayah < quranInfo.getNumberOfAyahs(ayah.sura) -> SuraAyah(ayah.sura, ayah.ayah + 1)
      ayah.sura < 114 -> SuraAyah(ayah.sura + 1, 1)
      else -> return
    }
    if (quranInfo.getPageFromSuraAyah(next.sura, next.ayah) !=
      quranInfo.getPageFromSuraAyah(ayah.sura, ayah.ayah)
    ) {
      turnedPageAfter = ayah
      recitationEventPresenter.onRecitationChange(next)
    }
  }

  private fun onIssue(issue: JSONObject) {
    val ayah = SuraAyah(issue.getInt("surah"), issue.getInt("ayah"))
    val kind = issue.optString("kind")
    val mistakes = if (kind in AYAH_LEVEL_KINDS) {
      listOf(TilawaRecitationState.Mistake(ayah, -1, kind))
    } else {
      val first = issue.getInt("word") + 1
      val count = issue.optInt("words", 1).coerceAtLeast(1)
      (first until first + count).map { TilawaRecitationState.Mistake(ayah, it, kind) }
    }
    // derselbe Fehler (Stelle und Art) nur einmal je Versuch; ein weiterer Fehler am selben Wort (z. B. Aussprache)
    // wird zusätzlich festgehalten und erscheint im Pop-up des Wortes. Wird die Stelle wiederholt (Markierung nicht
    // mehr „aktiv“), zählt ein neuer Fehler als nächster Versuch.
    val firstWord = mistakes.first().word
    val existing = state.mistakeAt(ayah, firstWord)
    val attempt = when {
      existing == null -> 1
      existing.status == TilawaRecitationState.Status.ACTIVE -> existing.attempt
      else -> existing.attempt + 1
    }
    if (state.history.value.any { it.ayah == ayah && it.word == firstWord && it.kind == kind && it.attempt == attempt }) {
      return
    }
    state.addMistakes(mistakes)

    val activity = activity
    activity?.window?.decorView?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    val wordText = issue.optString("word_text")
    // Aussprache-Fehler: welcher Buchstabe (z. B. „2. Rā (ر) – zu hell gesprochen“), im Wort rot markiert
    val siteLetter = issue.optString("site_letter")
    val siteDetail = issue.optString("site_detail")
    val detail = when {
      siteLetter.isNotEmpty() -> "$siteLetter – $siteDetail"
      else -> siteDetail // Stelle im Wort unbekannt: nur die Erklärung
    }
    // QuranApp: kein Einblenden mehr über der Seite – das Wort wird rot markiert, Antippen zeigt die Erklärung
    state.addHistory(
      TilawaRecitationState.HistoryEntry(
        ayah = ayah,
        word = firstWord,
        kind = kind,
        wordText = wordText,
        detail = detail,
        atMillis = System.currentTimeMillis(),
        words = mistakes.size,
        hlStart = issue.optInt("site_hl_start", -1),
        hlEnd = issue.optInt("site_hl_end", -1),
        attempt = attempt,
        clipFrom = clipSample(issue, "audio_from_ms"),
        clipTo = clipSample(issue, "audio_to_ms"),
      )
    )
  }

  private fun clipSample(issue: JSONObject, key: String): Long {
    if (!issue.has(key)) return -1
    return segmentStart + issue.optLong(key) * RecitationAudioLog.SAMPLE_RATE / 1000
  }

  /** QuranApp: Hörausschnitt abspielen – vorher die Aufnahme anhalten, sonst hört die Erkennung den Lautsprecher. */
  private fun beforeClipPlayback() {
    if (recitationEventPresenter.isListening()) pauseListening()
  }

  /** QuranApp: Antippen eines Wortes während der Rezitation – Fehler-Pop-up öffnen, wechseln oder schließen. */
  override fun onWordTapped(ayah: SuraAyah?, word: Int, rawX: Float, rawY: Float): Boolean {
    val activity = activity ?: return false
    val entries = if (ayah == null) emptyList() else state.history.value.filter { it.covers(ayah, word) }
    if (ayah == null || entries.isEmpty()) {
      // daneben getippt: ein offenes Pop-up schließen (und sonst nichts tun)
      return MistakePopup.dismiss()
    }
    val mistake = state.mistakeAt(ayah, word)
    val status = when (mistake?.status) {
      TilawaRecitationState.Status.RETRYING -> activity.getString(R.string.tilawa_popup_retrying)
      TilawaRecitationState.Status.CORRECTED -> activity.getString(R.string.tilawa_popup_corrected, mistake!!.attempt + 1)
      else -> if ((mistake?.attempt ?: 1) > 1) activity.getString(R.string.tilawa_popup_again, mistake!!.attempt) else null
    }
    MistakePopup.toggle(activity, ayah to word, entries, ::kindLabel, status, ::beforeClipPlayback, rawX, rawY)
    return true
  }

  /** QuranApp: Fehlerhistorie (Knopf in der Rezitationsleiste); ein Eintrag springt zur Stelle. */
  override fun showMistakeHistory() {
    val activity = activity ?: return
    MistakeHistoryDialog.show(activity, state.history.value, ::kindLabel, { entry ->
      recitationEventPresenter.onRecitationChange(entry.ayah)
    }, ::beforeClipPlayback)
  }

  private fun kindLabel(kind: String): Int = when (kind) {
    "possible_omission" -> R.string.tilawa_kind_omission
    "possible_substitution" -> R.string.tilawa_kind_substitution
    "possible_vowel" -> R.string.tilawa_kind_vowel
    "possible_repetition" -> R.string.tilawa_kind_repetition
    "possible_skipped_ayah" -> R.string.tilawa_kind_skipped_ayah
    "possible_addition" -> R.string.tilawa_kind_addition
    "possible_skipped_passage" -> R.string.tilawa_kind_skipped_passage
    else -> if (kind.startsWith("pron_")) TilawaSettingsDialog.classLabel(kind) else R.string.tilawa_kind_unclear_ayah
  }

  private fun keepScreenOn(on: Boolean) {
    val window = activity?.window ?: return
    if (on) {
      window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    } else {
      window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
  }

  private fun toast(resId: Int) {
    activity?.let { Toast.makeText(it, resId, Toast.LENGTH_SHORT).show() }
  }

  private class TilawaSession(private val start: SuraAyah) : RecitationSession {
    private val startTimeMillis = System.currentTimeMillis()
    private var current = start
    private val recited = linkedSetOf<SuraAyah>()

    fun onAyah(ayah: SuraAyah) {
      current = ayah
      recited.add(ayah)
    }

    override fun id(): String = startTimeMillis.toString()
    override fun startAyah(): SuraAyah = start
    override fun currentAyah(): SuraAyah = current
    override fun startedAt(): Long = startTimeMillis
    override fun recitation(): Recitation = object : Recitation {
      override fun recitedAyahs(): List<RecitedAyah> = recited.map { ayah ->
        object : RecitedAyah {
          override fun ayah(): SuraAyah = ayah
          override fun recitedSections(): List<RecitedSection> = emptyList()
        }
      }
    }
  }

  private companion object {
    const val REQUEST_RECORD_AUDIO = 4_711
    val AYAH_LEVEL_KINDS = setOf("possible_skipped_ayah", "unclear_ayah")
  }
}
