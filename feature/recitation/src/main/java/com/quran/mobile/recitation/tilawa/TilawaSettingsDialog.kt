package com.quran.mobile.recitation.tilawa

import android.app.Activity
import android.util.TypedValue
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.quran.mobile.recitation.R

/**
 * QuranApp: Dialog „Einstellungen der Erkennung“ – Modell, Modus, gemeldete Gedächtnisfehler und
 * Aussprache-/Tajwīd-Klassen an einer Stelle. [onSaved] bekommt die neuen Werte.
 */
object TilawaSettingsDialog {

  fun show(activity: Activity, current: TilawaSettings.Values, onSaved: (TilawaSettings.Values) -> Unit) {
    val density = activity.resources.displayMetrics.density
    val pad = (20 * density).toInt()
    val content = LinearLayout(activity).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(pad, pad / 2, pad, 0)
    }

    fun heading(textRes: Int) = TextView(activity).apply {
      setText(textRes)
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
      setTypeface(typeface, android.graphics.Typeface.BOLD)
      setPadding(0, pad / 2, 0, pad / 4)
    }

    fun note(textRes: Int) = TextView(activity).apply {
      setText(textRes)
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
      alpha = 0.7f
    }

    fun radio(textRes: Int) = RadioButton(activity).apply {
      id = View.generateViewId()
      setText(textRes)
    }

    // Modell
    content.addView(heading(R.string.tilawa_settings_model))
    val lite = radio(R.string.tilawa_settings_model_lite)
    val full = radio(R.string.tilawa_settings_model_full)
    val tierGroup = RadioGroup(activity).apply {
      addView(lite)
      addView(full)
      check(if (current.tier == "full") full.id else lite.id)
    }
    content.addView(tierGroup)
    content.addView(note(R.string.tilawa_settings_model_note))

    // Modus
    content.addView(heading(R.string.tilawa_settings_mode))
    val correction = radio(R.string.tilawa_settings_mode_correction)
    val tracking = radio(R.string.tilawa_settings_mode_tracking)
    val modeGroup = RadioGroup(activity).apply {
      addView(correction)
      addView(tracking)
      check(if (current.correctionMode) correction.id else tracking.id)
    }
    content.addView(modeGroup)

    // Gedächtnisfehler
    content.addView(heading(R.string.tilawa_settings_memorization))
    val memorizationBoxes = TilawaSettings.MEMORIZATION_CLASSES.associateWith { cls ->
      CheckBox(activity).apply {
        text = activity.getString(classLabel(cls))
        isChecked = cls in current.memorization
      }.also { content.addView(it) }
    }

    // Aussprache & Tajwīd
    content.addView(heading(R.string.tilawa_settings_pronunciation))
    val pronunciationOn = CheckBox(activity).apply {
      setText(R.string.tilawa_settings_pronunciation_on)
      isChecked = current.pronunciationEnabled
    }
    content.addView(pronunciationOn)
    content.addView(note(R.string.tilawa_settings_pronunciation_note))
    val pronunciationBoxes = TilawaSettings.PRONUNCIATION_CLASSES.associateWith { cls ->
      CheckBox(activity).apply {
        text = activity.getString(classLabel(cls))
        isChecked = cls in current.pronunciation
        setPadding(paddingLeft + pad / 2, paddingTop, paddingRight, paddingBottom)
      }.also { content.addView(it) }
    }

    // Aussprache-Klassen nur bei eingeschaltetem Aussprache-Modus und im Korrekturmodus bedienbar
    fun updateEnabled() {
      val correctionOn = modeGroup.checkedRadioButtonId == correction.id
      memorizationBoxes.values.forEach { it.isEnabled = correctionOn }
      pronunciationOn.isEnabled = correctionOn
      val classesOn = correctionOn && pronunciationOn.isChecked
      pronunciationBoxes.values.forEach { it.isEnabled = classesOn }
    }
    modeGroup.setOnCheckedChangeListener { _, _ -> updateEnabled() }
    pronunciationOn.setOnCheckedChangeListener { _, _ -> updateEnabled() }
    updateEnabled()

    AlertDialog.Builder(activity)
      .setTitle(R.string.tilawa_settings_title)
      .setView(ScrollView(activity).apply { addView(content) })
      .setPositiveButton(R.string.tilawa_settings_save) { _, _ ->
        onSaved(
          TilawaSettings.Values(
            tier = if (tierGroup.checkedRadioButtonId == full.id) "full" else "lite",
            correctionMode = modeGroup.checkedRadioButtonId == correction.id,
            memorization = memorizationBoxes.filterValues { it.isChecked }.keys,
            pronunciationEnabled = pronunciationOn.isChecked,
            pronunciation = pronunciationBoxes.filterValues { it.isChecked }.keys,
          )
        )
      }
      .setNegativeButton(R.string.tilawa_cancel, null)
      .show()
  }

  /** Anzeigename einer Tilawa-Fehlerklasse (auch für Fehlerhinweise „pron_<klasse>“). */
  fun classLabel(cls: String): Int = when (cls.removePrefix("pron_")) {
    "wrong_word" -> R.string.tilawa_kind_substitution
    "omitted_word" -> R.string.tilawa_kind_omission
    "added_word" -> R.string.tilawa_kind_addition
    "skipped_passage" -> R.string.tilawa_kind_skipped_passage
    "short_vowel" -> R.string.tilawa_pron_short_vowel
    "missing_shadda" -> R.string.tilawa_pron_missing_shadda
    "madd_natural" -> R.string.tilawa_pron_madd
    "ghunna" -> R.string.tilawa_pron_ghunna
    "qalqalah" -> R.string.tilawa_pron_qalqalah
    "tafkheem" -> R.string.tilawa_pron_tafkheem
    "consonant_h_ha" -> R.string.tilawa_pron_h_ha
    "consonant_ain_hamza" -> R.string.tilawa_pron_ain_hamza
    "consonant_sad_sin" -> R.string.tilawa_pron_sad_sin
    "consonant_dad_dal" -> R.string.tilawa_pron_dad_dal
    "consonant_ta_ta" -> R.string.tilawa_pron_ta_ta
    "consonant_qaf_kaf" -> R.string.tilawa_pron_qaf_kaf
    "consonant_dhal_zay" -> R.string.tilawa_pron_dhal_zay
    "consonant_tha_sin" -> R.string.tilawa_pron_tha_sin
    else -> R.string.tilawa_kind_unclear_ayah
  }
}
