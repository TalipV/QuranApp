package com.quran.labs.androidquran.quranapp

import android.app.Activity
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.widget.EditText
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import com.quran.labs.androidquran.R

/** QuranApp: Dialoge für die Fortschritts-Tracker. */
object ReadingProgressDialogs {

  private const val SURA_COUNT = 114

  /**
   * „Fortschritt merken in …“: Tracker wählen, die für [currentSura] gelten, oder mit
   * „＋ Neuer Tracker“ einen anlegen (Name, dann Geltungsbereich). Danach [onPicked].
   */
  fun pickTracker(
    activity: Activity,
    store: ReadingProgressStore,
    suraName: (Int) -> String,
    currentSura: Int,
    onPicked: (ReadingProgressStore.Tracker) -> Unit,
  ) {
    val trackers = store.trackersFor(currentSura)
    val labels = trackers.map { tracker -> label(activity, tracker, suraName) }.toTypedArray<CharSequence>()
    AlertDialog.Builder(activity)
      .setTitle(R.string.quranapp_tracker_pick_title)
      .setItems(labels) { _, which -> onPicked(trackers[which]) }
      .setNeutralButton(R.string.quranapp_tracker_new) { _, _ ->
        askName(activity, R.string.quranapp_tracker_new_title, "") { name ->
          askScope(activity, suraName, emptySet(), currentSura) { suras ->
            val tracker = store.create(name, suras)
            // nur merken, wenn der neue Tracker auch für diese Sure gilt
            if (tracker.appliesTo(currentSura)) onPicked(tracker)
          }
        }
      }
      .setNegativeButton(R.string.quranapp_tracker_cancel, null)
      .show()
  }

  /** Namenseingabe für einen neuen oder umbenannten Tracker. */
  fun askName(activity: Activity, titleRes: Int, initial: String, onName: (String) -> Unit) {
    val density = activity.resources.displayMetrics.density
    val input = EditText(activity).apply {
      inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
      setSingleLine(true)
      setText(initial)
      setSelection(initial.length)
      hint = activity.getString(R.string.quranapp_tracker_name_hint)
    }
    val frame = FrameLayout(activity).apply {
      val pad = (20 * density).toInt()
      setPadding(pad, pad / 2, pad, 0)
      addView(input)
    }
    AlertDialog.Builder(activity)
      .setTitle(titleRes)
      .setView(frame)
      .setPositiveButton(R.string.quranapp_tracker_ok) { _, _ ->
        val name = input.text.toString().trim()
        if (name.isNotEmpty()) onName(name)
      }
      .setNegativeButton(R.string.quranapp_tracker_cancel, null)
      .show()
  }

  /**
   * Geltungsbereich: „Ganzer Koran“ oder „Nur bestimmte Suren …“ (Liste zum Ankreuzen).
   * [current]: bisheriger Bereich; [preselect]: Sure, die beim Ankreuzen vorgewählt ist (0 = keine).
   * [onScope] bekommt die gewählten Suren (leer = ganzer Koran).
   */
  fun askScope(
    activity: Activity,
    suraName: (Int) -> String,
    current: Set<Int>,
    preselect: Int,
    onScope: (Set<Int>) -> Unit,
  ) {
    val options = arrayOf<CharSequence>(
      activity.getString(R.string.quranapp_tracker_scope_all),
      activity.getString(R.string.quranapp_tracker_scope_suras),
    )
    AlertDialog.Builder(activity)
      .setTitle(R.string.quranapp_tracker_scope_title)
      .setSingleChoiceItems(options, if (current.isEmpty()) 0 else 1) { dialog, which ->
        dialog.dismiss()
        if (which == 0) {
          onScope(emptySet())
        } else {
          val initial = current.ifEmpty { if (preselect in 1..SURA_COUNT) setOf(preselect) else emptySet() }
          pickSuras(activity, suraName, initial, onScope)
        }
      }
      .setNegativeButton(R.string.quranapp_tracker_cancel, null)
      .show()
  }

  private fun pickSuras(activity: Activity, suraName: (Int) -> String, initial: Set<Int>, onScope: (Set<Int>) -> Unit) {
    val labels = Array<CharSequence>(SURA_COUNT) { i -> "${i + 1}. ${suraName(i + 1)}" }
    val checked = BooleanArray(SURA_COUNT) { i -> (i + 1) in initial }
    AlertDialog.Builder(activity)
      .setTitle(R.string.quranapp_tracker_scope_suras)
      .setMultiChoiceItems(labels, checked) { _, which, isChecked -> checked[which] = isChecked }
      .setPositiveButton(R.string.quranapp_tracker_ok) { _, _ ->
        // nichts angekreuzt = ganzer Koran
        onScope(checked.indices.filter { checked[it] }.map { it + 1 }.toSet())
      }
      .setNegativeButton(R.string.quranapp_tracker_cancel, null)
      .show()
  }

  /** Zweizeilig: Name, darunter klein die gemerkte Stelle (falls vorhanden). */
  private fun label(
    activity: Activity,
    tracker: ReadingProgressStore.Tracker,
    suraName: (Int) -> String,
  ): CharSequence {
    val text = SpannableStringBuilder(tracker.name)
    if (tracker.hasPosition) {
      val start = text.length
      text.append("\n")
      text.append(activity.getString(R.string.quranapp_tracker_position, suraName(tracker.sura), tracker.ayah))
      text.setSpan(RelativeSizeSpan(0.8f), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return text
  }
}
