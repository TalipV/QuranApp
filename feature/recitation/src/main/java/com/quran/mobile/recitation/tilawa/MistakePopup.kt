package com.quran.mobile.recitation.tilawa

import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import com.quran.data.model.SuraAyah
import com.quran.mobile.recitation.R

/**
 * QuranApp: Erklärung zu einem rot markierten Fehlerwort, geöffnet durch Antippen des Wortes auf der Seite.
 * Es ist immer höchstens ein Pop-up offen: dasselbe Wort nochmals antippen schließt es, ein anderes Fehlerwort
 * ersetzt es, Antippen daneben schließt es. Das Pop-up erscheint über dem Wort (unter ihm, wenn oben kein Platz ist).
 */
object MistakePopup {

  private var popup: PopupWindow? = null
  private var shownFor: Pair<SuraAyah, Int>? = null

  /** Schließt ein offenes Pop-up; true, wenn eines offen war. */
  fun dismiss(): Boolean {
    RecitationClipPlayer.stop()
    val open = popup?.isShowing == true
    popup?.dismiss()
    popup = null
    shownFor = null
    return open
  }

  fun toggle(
    activity: Activity,
    key: Pair<SuraAyah, Int>,
    entries: List<TilawaRecitationState.HistoryEntry>,
    kindLabel: (String) -> Int,
    /** z. B. „Wird gerade wiederholt …“ oder „Beim 2. Versuch richtig“; null = nichts */
    status: String?,
    /** vor dem Abspielen eines Hörausschnitts (Aufnahme anhalten) */
    beforePlay: () -> Unit,
    rawX: Float,
    rawY: Float,
  ) {
    val sameWord = shownFor == key && popup?.isShowing == true
    dismiss()
    if (sameWord || activity.isFinishing) return

    val density = activity.resources.displayMetrics.density
    val pad = (12 * density).toInt()
    val content = LinearLayout(activity).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(pad, pad * 3 / 4, pad, pad * 3 / 4)
      background = GradientDrawable().apply {
        cornerRadius = 12 * density
        setColor(0xF2202020.toInt())
      }
      elevation = 8 * density
    }

    val word = entries.firstOrNull { it.wordText.isNotEmpty() }
    if (word != null) {
      val withLetter = entries.firstOrNull { it.hlStart >= 0 } ?: word
      content.addView(TextView(activity).apply {
        text = MistakeBanner.highlighted(withLetter.wordText, withLetter.hlStart, withLetter.hlEnd)
        setTextColor(0xFFFFFFFF.toInt())
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
        gravity = Gravity.CENTER_HORIZONTAL
        textDirection = View.TEXT_DIRECTION_RTL
      }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    if (status != null) {
      content.addView(TextView(activity).apply {
        text = status
        setTextColor(0xFFA5D6A7.toInt())
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, pad / 3, 0, 0)
      })
    }
    entries.forEach { entry ->
      content.addView(TextView(activity).apply {
        val label = activity.getString(kindLabel(entry.kind))
        text = if (entry.attempt > 1) activity.getString(R.string.tilawa_popup_attempt, label, entry.attempt) else label
        setTextColor(0xFFFFFFFF.toInt())
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, pad / 3, 0, 0)
      })
      if (entry.detail.isNotEmpty()) {
        content.addView(TextView(activity).apply {
          text = entry.detail
          setTextColor(0xFFFFCDD2.toInt())
          setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        })
      }
      clipButton(activity, entry, 0xFF90CAF9.toInt(), beforePlay)?.let { content.addView(it) }
    }
    content.addView(TextView(activity).apply {
      text = activity.getString(R.string.tilawa_popup_position, key.first.sura, key.first.ayah)
      setTextColor(0xB3FFFFFF.toInt())
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
      setPadding(0, pad / 3, 0, 0)
    })

    val screen = activity.resources.displayMetrics
    val maxWidth = (screen.widthPixels - 2 * pad).coerceAtMost((360 * density).toInt())
    content.measure(
      View.MeasureSpec.makeMeasureSpec(maxWidth, View.MeasureSpec.AT_MOST),
      View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
    )
    val width = content.measuredWidth
    val height = content.measuredHeight
    val gap = (24 * density).toInt()
    val x = (rawX.toInt() - width / 2).coerceIn(pad, (screen.widthPixels - width - pad).coerceAtLeast(pad))
    val above = rawY.toInt() - height - gap
    val y = if (above > (80 * density).toInt()) above else rawY.toInt() + gap

    // Berührungen außerhalb gehen an die Seite weiter (dort entscheidet das Antippen über Schließen/Wechseln)
    val window = PopupWindow(content, width, height, false).apply {
      isOutsideTouchable = false
      isTouchable = true
      elevation = 8 * density
    }
    content.setOnClickListener { dismiss() }
    window.showAtLocation(activity.window.decorView, Gravity.NO_GRAVITY, x, y)
    popup = window
    shownFor = key
  }
}
