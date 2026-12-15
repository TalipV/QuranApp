package com.quran.labs.androidquran.quranapp

import android.app.Activity
import android.content.DialogInterface
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.RadioButton
import android.widget.RadioGroup
import androidx.appcompat.app.AlertDialog
import com.quran.labs.androidquran.R

/** QuranApp: Dialoge für die Fortschritts-Tracker. */
object ReadingProgressDialogs {

  private const val SURA_COUNT = 114

  /**
   * „Fortschritt merken in …“: Tracker wählen, die für [currentSura] gelten, oder mit
   * „＋ Neuer Tracker“ einen anlegen. Danach [onPicked].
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
        editTracker(activity, suraName, R.string.quranapp_tracker_new_title, "", emptySet(), currentSura, true) { name, suras ->
          val tracker = store.create(name, suras)
          // nur merken, wenn der neue Tracker auch für diese Sure gilt
          if (tracker.appliesTo(currentSura)) onPicked(tracker)
        }
      }
      .setNegativeButton(R.string.quranapp_tracker_cancel, null)
      .show()
  }

  /**
   * Ein Dialog für Name und Geltungsbereich (Anlegen und Bearbeiten):
   * Namensfeld, darunter „Ganzer Koran“ / „Nur bestimmte Suren“ und die Suren-Liste zum Ankreuzen,
   * die nur bei „Nur bestimmte Suren“ bedienbar ist (sonst ausgegraut).
   *
   * [preselect]: Sure, die beim Umschalten auf „Nur bestimmte Suren“ vorgewählt wird, wenn noch
   * nichts angekreuzt ist. [scopeEditable] = false (z. B. „Standard“): Bereich fest „Ganzer Koran“.
   * [onDone] bekommt Name und Suren (leer = ganzer Koran).
   */
  fun editTracker(
    activity: Activity,
    suraName: (Int) -> String,
    titleRes: Int,
    initialName: String,
    initialSuras: Set<Int>,
    preselect: Int,
    scopeEditable: Boolean,
    onDone: (String, Set<Int>) -> Unit,
  ) {
    val density = activity.resources.displayMetrics.density
    val pad = (20 * density).toInt()

    val input = EditText(activity).apply {
      inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
      setSingleLine(true)
      setText(initialName)
      setSelection(initialName.length)
      hint = activity.getString(R.string.quranapp_tracker_name_hint)
    }

    val allQuran = RadioButton(activity).apply {
      id = View.generateViewId()
      text = activity.getString(R.string.quranapp_tracker_scope_all)
    }
    val someSuras = RadioButton(activity).apply {
      id = View.generateViewId()
      text = activity.getString(R.string.quranapp_tracker_scope_suras)
    }
    val scope = RadioGroup(activity).apply {
      orientation = RadioGroup.VERTICAL
      setPadding(0, pad / 2, 0, 0)
      addView(allQuran)
      addView(someSuras)
    }

    val labels = List(SURA_COUNT) { i -> "${i + 1}. ${suraName(i + 1)}" }
    val list = ListView(activity).apply {
      choiceMode = ListView.CHOICE_MODE_MULTIPLE
      adapter = ArrayAdapter(activity, android.R.layout.simple_list_item_multiple_choice, labels)
      initialSuras.filter { it in 1..SURA_COUNT }.forEach { setItemChecked(it - 1, true) }
    }

    fun setListEnabled(enabled: Boolean) {
      list.isEnabled = enabled
      list.alpha = if (enabled) 1f else 0.38f
      if (enabled && list.checkedItemCount == 0 && preselect in 1..SURA_COUNT) {
        list.setItemChecked(preselect - 1, true)
        list.setSelection((preselect - 1 - 2).coerceAtLeast(0))
      }
    }

    scope.check(if (initialSuras.isEmpty()) allQuran.id else someSuras.id)
    scope.setOnCheckedChangeListener { _, checkedId -> setListEnabled(checkedId == someSuras.id) }
    setListEnabled(initialSuras.isNotEmpty())
    if (initialSuras.isNotEmpty()) list.setSelection((initialSuras.min() - 1 - 2).coerceAtLeast(0))
    if (!scopeEditable) {
      allQuran.isEnabled = false
      someSuras.isEnabled = false
    }

    val content = LinearLayout(activity).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(pad, pad / 2, pad, 0)
      addView(input)
      addView(scope)
      addView(list, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (260 * density).toInt()))
    }

    val dialog = AlertDialog.Builder(activity)
      .setTitle(titleRes)
      .setView(content)
      .setPositiveButton(R.string.quranapp_tracker_ok, null)
      .setNegativeButton(R.string.quranapp_tracker_cancel, null)
      .show()

    // OK nur mit Namen; sonst Hinweis am Feld und Dialog bleibt offen
    dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
      val name = input.text.toString().trim()
      if (name.isEmpty()) {
        input.error = activity.getString(R.string.quranapp_tracker_name_missing)
        return@setOnClickListener
      }
      val suras = if (scopeEditable && scope.checkedRadioButtonId == someSuras.id) {
        val checked = list.checkedItemPositions
        (0 until SURA_COUNT).filter { checked.get(it) }.map { it + 1 }.toSet()
      } else {
        emptySet()
      }
      dialog.dismiss()
      onDone(name, suras)
    }
  }

  /** Zweizeilig: Name, darunter klein die gemerkte Stelle mit Seite (falls vorhanden). */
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
      if (tracker.page > 0) {
        text.append(" · ")
        text.append(activity.getString(R.string.quranapp_tracker_page, tracker.page))
      }
      text.setSpan(RelativeSizeSpan(0.8f), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return text
  }
}
