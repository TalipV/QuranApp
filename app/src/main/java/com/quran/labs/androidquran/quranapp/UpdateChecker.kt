package com.quran.labs.androidquran.quranapp

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.quran.labs.androidquran.BuildConfig
import com.quran.labs.androidquran.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber
import java.net.HttpURLConnection
import java.net.URL

/**
 * QuranApp: Update-Check gegen das GitHub-Release `latest`.
 *
 * - Nur vom Hauptbildschirm aus ([onMainScreenResumed]), Netz im Hintergrund, höchstens alle 5 Minuten
 *   (GitHub erlaubt ohne Anmeldung 60 Anfragen pro Stunde und IP).
 * - Fehler (offline, HTTP ≠ 200, Release ohne Assets) werden nur geloggt.
 * - Die gefundene Version wird gespeichert; beim nächsten Start erscheint der Dialog sofort.
 * - Der Dialog ist nicht abbrechbar; „3 Stunden stumm“ schließt ihn für 3 Stunden.
 */
object UpdateChecker {

  // Aus `git remote get-url origin` (https://github.com/TalipV/QuranApp)
  private const val OWNER = "TalipV"
  private const val REPO = "QuranApp"
  private const val API_URL = "https://api.github.com/repos/$OWNER/$REPO/releases/tags/latest"
  private const val DOWNLOAD_PAGE = "https://github.com/$OWNER/$REPO/releases/tag/latest"

  private const val TIMEOUT_MS = 15_000
  private const val CHECK_INTERVAL_MS = 5 * 60 * 1000L
  private const val MUTE_MS = 3 * 60 * 60 * 1000L

  private const val PREFS = "quranapp_update"
  private const val KEY_LAST_CHECK = "lastCheckAt"
  private const val KEY_FOUND_VERSION = "foundVersion"
  private const val KEY_MUTE_UNTIL = "muteUntil"

  private val VERSION_REGEX = Regex("""\d+(?:\.\d+)+""")

  private var checkRunning = false
  private var dialog: AlertDialog? = null

  /** Aufruf aus dem onResume des Hauptbildschirms. */
  fun onMainScreenResumed(activity: AppCompatActivity) {
    showDialogIfNeeded(activity)

    val prefs = prefs(activity)
    val now = System.currentTimeMillis()
    val lastCheck = prefs.getLong(KEY_LAST_CHECK, 0L)
    // lastCheck in der Zukunft = Uhr wurde verstellt → trotzdem prüfen
    if (checkRunning || (lastCheck in (now - CHECK_INTERVAL_MS + 1)..now)) return

    checkRunning = true
    prefs.edit().putLong(KEY_LAST_CHECK, now).apply()
    activity.lifecycleScope.launch {
      try {
        val version = withContext(Dispatchers.IO) { fetchReleaseVersion() }
        if (version != null) {
          prefs.edit().putString(KEY_FOUND_VERSION, version).apply()
          if (activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) showDialogIfNeeded(activity)
        }
      } finally {
        // auch wenn die Activity vorher endet (Coroutine abgebrochen)
        checkRunning = false
      }
    }
  }

  /** Version aus dem Titel des Releases `latest`, oder null (Fehler werden nur geloggt). */
  private fun fetchReleaseVersion(): String? {
    var connection: HttpURLConnection? = null
    return try {
      connection = (URL(API_URL).openConnection() as HttpURLConnection).apply {
        connectTimeout = TIMEOUT_MS
        readTimeout = TIMEOUT_MS
        setRequestProperty("Accept", "application/vnd.github+json")
        setRequestProperty("User-Agent", "QuranApp-UpdateCheck/${BuildConfig.VERSION_NAME}")
      }
      val code = connection.responseCode
      if (code != HttpURLConnection.HTTP_OK) {
        Timber.w("Update-Check: HTTP %d", code)
        return null
      }
      val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
      val assets = json.optJSONArray("assets")
      if (assets == null || assets.length() == 0) {
        Timber.w("Update-Check: Release ohne Assets, ignoriert")
        return null
      }
      val title = json.optString("name")
      val version = VERSION_REGEX.find(title)?.value
      if (version == null) Timber.w("Update-Check: keine Version im Titel „%s“", title)
      version
    } catch (e: Exception) {
      Timber.w(e, "Update-Check fehlgeschlagen")
      null
    } finally {
      connection?.disconnect()
    }
  }

  private fun showDialogIfNeeded(activity: AppCompatActivity) {
    if (dialog?.isShowing == true || activity.isFinishing) return
    val prefs = prefs(activity)
    val found = prefs.getString(KEY_FOUND_VERSION, null) ?: return
    val installed = BuildConfig.VERSION_NAME
    if (compareVersions(found, installed) <= 0) return

    val now = System.currentTimeMillis()
    val muteUntil = prefs.getLong(KEY_MUTE_UNTIL, 0L)
    // Stummende mehr als 3 h in der Zukunft = Uhr wurde verstellt → gilt nicht
    if (muteUntil > now && muteUntil - now <= MUTE_MS) return

    val shown = AlertDialog.Builder(activity)
      .setTitle(R.string.quranapp_update_title)
      .setMessage(activity.getString(R.string.quranapp_update_message, installed, found))
      .setCancelable(false)
      .setPositiveButton(R.string.quranapp_update_open, null)
      .setNegativeButton(R.string.quranapp_update_mute, null)
      .create()
    shown.setCanceledOnTouchOutside(false)
    shown.show()
    // eigene Listener, damit „Downloadseite öffnen“ den Dialog nicht schließt
    shown.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { openDownloadPage(activity) }
    shown.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
      prefs.edit().putLong(KEY_MUTE_UNTIL, System.currentTimeMillis() + MUTE_MS).apply()
      shown.dismiss()
    }
    dialog = shown
    activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
      override fun onDestroy(owner: LifecycleOwner) {
        shown.dismiss()
        if (dialog === shown) dialog = null
      }
    })
  }

  private fun openDownloadPage(activity: AppCompatActivity) {
    try {
      activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DOWNLOAD_PAGE)))
    } catch (e: Exception) {
      Timber.w(e, "Downloadseite konnte nicht geöffnet werden")
    }
  }

  /** Numerisch Segment für Segment; fehlende Segmente = 0, Zusätze wie „-debug“ werden ignoriert. */
  internal fun compareVersions(a: String, b: String): Int {
    val x = segments(a)
    val y = segments(b)
    for (i in 0 until maxOf(x.size, y.size)) {
      val c = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
      if (c != 0) return c
    }
    return 0
  }

  private fun segments(version: String): List<Int> =
    (VERSION_REGEX.find(version)?.value ?: version.takeWhile { it.isDigit() })
      .split('.')
      .map { it.toIntOrNull() ?: 0 }

  private fun prefs(context: Context): SharedPreferences =
    context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
