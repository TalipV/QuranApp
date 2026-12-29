package com.quran.mobile.recitation.tilawa

import android.app.Activity
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.quran.mobile.recitation.R
import java.text.DateFormat
import java.util.Date

/**
 * QuranApp: Fehlerhistorie der Rezitation (Knopf in der Rezitationsleiste). Fehler gruppiert nach Fehlerart,
 * jeder Abschnitt ein- und ausklappbar; je Eintrag Vers, Wort, Uhrzeit und (bei Aussprache) der Buchstabe.
 * Ein Eintrag antippen springt zur Stelle.
 */
object MistakeHistoryDialog {

  fun show(
    activity: Activity,
    entries: List<TilawaRecitationState.HistoryEntry>,
    labelOf: (kind: String) -> Int,
    onEntryClicked: (TilawaRecitationState.HistoryEntry) -> Unit,
    /** vor dem Abspielen eines Hörausschnitts (Aufnahme anhalten) */
    beforePlay: () -> Unit = {},
  ) {
    val density = activity.resources.displayMetrics.density
    val pad = (16 * density).toInt()
    val timeFormat = DateFormat.getTimeInstance(DateFormat.MEDIUM)
    var dialog: AlertDialog? = null

    val content = LinearLayout(activity).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(pad, pad / 2, pad, pad / 2)
    }

    if (entries.isEmpty()) {
      content.addView(TextView(activity).apply {
        setText(R.string.tilawa_history_empty)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setPadding(0, pad / 2, 0, pad / 2)
      })
    }

    // Gruppen: häufigste Fehlerart zuerst, innerhalb chronologisch
    entries.groupBy { it.kind }
      .entries
      .sortedByDescending { it.value.size }
      .forEach { (kind, group) ->
        val items = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val header = TextView(activity).apply {
          setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
          setTypeface(typeface, Typeface.BOLD)
          setPadding(0, pad / 2, 0, pad / 2)
          isClickable = true
        }
        val title = "${activity.getString(labelOf(kind))} (${group.size})"
        fun updateHeader() {
          header.text = "${if (items.visibility == View.VISIBLE) "▾" else "▸"}  $title"
        }
        header.setOnClickListener {
          items.visibility = if (items.visibility == View.VISIBLE) View.GONE else View.VISIBLE
          updateHeader()
        }
        updateHeader()

        group.sortedBy { it.atMillis }.forEach { entry ->
          items.addView(entryRow(activity, entry, timeFormat, pad, beforePlay) {
            dialog?.dismiss()
            onEntryClicked(entry)
          })
        }
        content.addView(header)
        content.addView(items)
      }

    dialog = AlertDialog.Builder(activity)
      .setTitle(activity.getString(R.string.tilawa_history_title, entries.size))
      .setView(ScrollView(activity).apply { addView(content) })
      .setPositiveButton(R.string.tilawa_history_close, null)
      .setOnDismissListener { RecitationClipPlayer.stop() }
      .show()
  }

  private fun entryRow(
    activity: Activity,
    entry: TilawaRecitationState.HistoryEntry,
    timeFormat: DateFormat,
    pad: Int,
    beforePlay: () -> Unit,
    onClick: () -> Unit,
  ): View {
    val place = if (entry.word > 0) {
      activity.getString(R.string.tilawa_history_where_word, entry.ayah.sura, entry.ayah.ayah, entry.word)
    } else {
      activity.getString(R.string.tilawa_history_where_ayah, entry.ayah.sura, entry.ayah.ayah)
    }
    val where = if (entry.attempt > 1) "$place · ${activity.getString(R.string.tilawa_history_attempt, entry.attempt)}" else place
    return LinearLayout(activity).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(pad, pad / 3, 0, pad / 3)
      isClickable = true
      background = TypedValue().let { value ->
        activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)
        activity.getDrawable(value.resourceId)
      }
      setOnClickListener { onClick() }

      addView(LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(TextView(activity).apply {
          text = where
          setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (entry.wordText.isNotEmpty()) {
          addView(TextView(activity).apply {
            text = entry.wordText
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            textDirection = View.TEXT_DIRECTION_RTL
            setPadding(pad / 2, 0, pad / 2, 0)
          })
        }
        addView(TextView(activity).apply {
          text = timeFormat.format(Date(entry.atMillis))
          setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
          alpha = 0.7f
        })
      })
      if (entry.detail.isNotEmpty()) {
        addView(TextView(activity).apply {
          text = entry.detail
          setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
          alpha = 0.8f
        })
      }
      clipButton(activity, entry, null, beforePlay)?.let { addView(it) }
    }
  }
}
