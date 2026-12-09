package com.quran.labs.androidquran.quranapp

import android.app.Activity
import android.text.format.DateUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.R

/**
 * QuranApp: Eine Zeile „Tracker“ auf der Startseite. Antippen öffnet ein Pop-up mit allen Trackern:
 * einen Tracker antippen springt zu seiner gemerkten Aya (wird im Leser hervorgehoben), „⋮“ bietet
 * Bearbeiten, (bei Suren-Bereich) „Auf Anfang der Sure setzen“ und Löschen.
 */
class ReadingProgressHomeSection(
  private val activity: Activity,
  private val container: LinearLayout,
  private val store: ReadingProgressStore,
  private val suraName: (Int) -> String,
  /** Seite einer Aya (für „Auf Anfang der Sure setzen“) */
  private val pageOf: (sura: Int, ayah: Int) -> Int,
  private val open: (SuraAyah) -> Unit,
) {

  private val density = activity.resources.displayMetrics.density
  private var picker: AlertDialog? = null

  fun render() {
    container.removeAllViews()
    val trackers = store.trackers()
    // nur „Standard“ ohne Stelle = noch nichts zu zeigen
    val show = trackers.any { it.hasPosition || !it.isDefault }
    container.visibility = if (show) View.VISIBLE else View.GONE
    if (show) container.addView(headerRow(trackers))
  }

  /** „Tracker“ mit Anzahl und zuletzt benutzter Stelle; Antippen öffnet die Auswahl. */
  private fun headerRow(trackers: List<ReadingProgressStore.Tracker>): View {
    val pad = (12 * density).toInt()
    val latest = trackers.filter { it.hasPosition }.maxByOrNull { it.updatedAt }
    val subtitleText = if (latest != null) {
      activity.getString(
        R.string.quranapp_tracker_header_details,
        trackers.size,
        "${latest.name} – ${activity.getString(R.string.quranapp_tracker_position, suraName(latest.sura), latest.ayah)}",
      )
    } else {
      activity.getString(R.string.quranapp_tracker_header_count, trackers.size)
    }
    return LinearLayout(activity).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(pad, pad / 2, pad, pad / 2)
      background = selectableBackground()
      isClickable = true
      setOnClickListener { showPicker() }
      addView(TextView(activity).apply {
        setText(R.string.quranapp_tracker_header)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setTypeface(typeface, android.graphics.Typeface.BOLD)
      })
      addView(TextView(activity).apply {
        text = subtitleText
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        alpha = 0.75f
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
      })
    }
  }

  /** Pop-up mit allen Trackern: mit Stelle zuerst (zuletzt benutzte oben), dann die übrigen. */
  private fun showPicker() {
    val trackers = store.trackers()
    val ordered = trackers.filter { it.hasPosition }.sortedByDescending { it.updatedAt } +
      trackers.filterNot { it.hasPosition }
    val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    ordered.forEach { list.addView(trackerRow(it)) }

    picker?.dismiss()
    picker = AlertDialog.Builder(activity)
      .setTitle(R.string.quranapp_tracker_header)
      .setView(ScrollView(activity).apply { addView(list) })
      .setNegativeButton(R.string.quranapp_tracker_close, null)
      .show()
  }

  private fun trackerRow(tracker: ReadingProgressStore.Tracker): View {
    val pad = (12 * density).toInt()
    val title = TextView(activity).apply {
      text = tracker.name
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
      setTypeface(typeface, android.graphics.Typeface.BOLD)
    }
    val details = if (tracker.hasPosition) {
      buildString {
        append(activity.getString(R.string.quranapp_tracker_position, suraName(tracker.sura), tracker.ayah))
        append(" · ")
        append(activity.getString(R.string.quranapp_tracker_page, tracker.page))
        append(" · ")
        append(
          DateUtils.getRelativeTimeSpanString(
            tracker.updatedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
          )
        )
        if (tracker.completedCount > 0) {
          append(" · ")
          append(activity.getString(R.string.quranapp_tracker_completed_count, tracker.completedCount))
        }
      }
    } else {
      activity.getString(R.string.quranapp_tracker_no_position)
    }
    val subtitle = TextView(activity).apply {
      text = details
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
      alpha = 0.75f
    }
    val texts = LinearLayout(activity).apply {
      orientation = LinearLayout.VERTICAL
      addView(title)
      addView(subtitle)
    }
    val more = ImageButton(activity).apply {
      setImageResource(R.drawable.ic_quranapp_more)
      contentDescription = activity.getString(R.string.quranapp_tracker_more)
      background = selectableBackground()
      setOnClickListener { showMenu(it, tracker) }
    }

    return LinearLayout(activity).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(pad * 2, pad / 2, pad, pad / 2)
      background = selectableBackground()
      isClickable = true
      setOnClickListener {
        if (tracker.hasPosition) {
          picker?.dismiss()
          open(SuraAyah(tracker.sura, tracker.ayah))
        } else {
          Toast.makeText(activity, R.string.quranapp_tracker_no_position, Toast.LENGTH_SHORT).show()
        }
      }
      addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
      addView(more, LinearLayout.LayoutParams((40 * density).toInt(), (40 * density).toInt()))
    }
  }

  private fun showMenu(anchor: View, tracker: ReadingProgressStore.Tracker) {
    PopupMenu(activity, anchor).apply {
      menu.add(0, MENU_EDIT, 0, R.string.quranapp_tracker_edit)
      if (tracker.suras.isNotEmpty()) menu.add(0, MENU_RESET_START, 1, R.string.quranapp_tracker_reset_start)
      if (!tracker.isDefault) menu.add(0, MENU_DELETE, 2, R.string.quranapp_tracker_delete)
      setOnMenuItemClickListener { item ->
        when (item.itemId) {
          MENU_EDIT -> ReadingProgressDialogs.editTracker(
            activity, suraName, R.string.quranapp_tracker_edit, tracker.name, tracker.suras,
            tracker.sura, !tracker.isDefault
          ) { name, suras ->
            store.update(tracker.id, name, suras)
            refresh()
          }
          MENU_RESET_START -> {
            val sura = tracker.suras.min()
            store.mark(tracker.id, sura, 1, pageOf(sura, 1), isLastAyahOfSura = false)
            Toast.makeText(
              activity,
              activity.getString(
                R.string.quranapp_tracker_reset_start_done,
                tracker.name,
                activity.getString(R.string.quranapp_tracker_position, suraName(sura), 1),
              ),
              Toast.LENGTH_SHORT
            ).show()
            refresh()
          }
          MENU_DELETE -> {
            store.delete(tracker.id)
            refresh()
          }
        }
        true
      }
      show()
    }
  }

  /** Zeile auf der Startseite und (falls offen) das Pop-up neu aufbauen. */
  private fun refresh() {
    render()
    if (picker?.isShowing == true) showPicker()
  }

  private fun selectableBackground() = TypedValue().let { value ->
    activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)
    activity.getDrawable(value.resourceId)
  }

  private companion object {
    const val MENU_EDIT = 1
    const val MENU_DELETE = 2
    const val MENU_RESET_START = 3
  }
}
