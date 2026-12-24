package com.quran.mobile.recitation.tilawa

import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * QuranApp: Einblendung für Fehlerhinweise oben auf der Seite (statt Toast, der auf neueren Android-Versionen
 * keine Farben zeigt). Zeigt das Wort groß in arabischer Schrift – bei Aussprache-Fehlern mit dem betroffenen
 * Buchstaben in Rot – und darunter, was gemeint ist. Verschwindet nach einigen Sekunden oder beim Antippen.
 */
object MistakeBanner {

  private const val TAG = "quranapp_mistake_banner"
  private const val SHOW_MS = 7_000L
  private const val HIGHLIGHT_COLOR = 0xFFFF5252.toInt()

  /** Wort mit eingefärbtem Buchstaben [start, end) (außerhalb des Wortes = ohne Färbung). */
  fun highlighted(word: String, start: Int, end: Int): CharSequence {
    if (start < 0 || end <= start || end > word.length) return word
    // Vokal- und Tajwīd-Zeichen des Buchstabens (Šadda, Fatḥa, Madda …) mitfärben, sonst wirken sie abgetrennt.
    // Nur die Farbe ändern: Fett (bzw. jede Schriftänderung) im Wort zerlegt es in Stücke, und die arabischen
    // Buchstaben verbinden sich nicht mehr.
    var to = end
    while (to < word.length && Character.getType(word[to]) == Character.NON_SPACING_MARK.toInt()) to++
    return SpannableString(word).apply {
      setSpan(ForegroundColorSpan(HIGHLIGHT_COLOR), start, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
  }

  fun show(activity: Activity, title: String, word: CharSequence?, detail: String?) {
    val root = activity.findViewById<FrameLayout>(android.R.id.content) ?: return
    root.findViewWithTag<View>(TAG)?.let { root.removeView(it) }
    val density = activity.resources.displayMetrics.density
    val pad = (12 * density).toInt()

    val box = LinearLayout(activity).apply {
      tag = TAG
      orientation = LinearLayout.VERTICAL
      setPadding(pad, pad, pad, pad)
      background = GradientDrawable().apply {
        cornerRadius = 12 * density
        setColor(0xEE202020.toInt())
      }
      elevation = 8 * density
      isClickable = true
      setOnClickListener { root.removeView(this) }
    }
    box.addView(TextView(activity).apply {
      text = title
      setTextColor(0xFFFFFFFF.toInt())
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
    })
    if (!word.isNullOrEmpty()) {
      box.addView(TextView(activity).apply {
        text = word
        setTextColor(0xFFFFFFFF.toInt())
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
        gravity = Gravity.CENTER_HORIZONTAL
        textDirection = View.TEXT_DIRECTION_RTL
        setPadding(0, pad / 2, 0, pad / 2)
      }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }
    if (!detail.isNullOrEmpty()) {
      box.addView(TextView(activity).apply {
        text = detail
        setTextColor(0xFFFFCDD2.toInt())
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTypeface(typeface, Typeface.BOLD)
      })
    }

    // unter Statusleiste und Titelleiste
    val statusBar = ViewCompat.getRootWindowInsets(root)
      ?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
    val params = FrameLayout.LayoutParams(
      FrameLayout.LayoutParams.MATCH_PARENT,
      FrameLayout.LayoutParams.WRAP_CONTENT,
      Gravity.TOP,
    ).apply {
      topMargin = statusBar + (64 * density).toInt()
      leftMargin = (16 * density).toInt()
      rightMargin = (16 * density).toInt()
    }
    root.addView(box, params)
    box.postDelayed({ if (box.parent === root) root.removeView(box) }, SHOW_MS)
  }
}
