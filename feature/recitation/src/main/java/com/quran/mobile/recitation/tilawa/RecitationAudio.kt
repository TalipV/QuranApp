package com.quran.mobile.recitation.tilawa

import android.app.Activity
import android.content.Context
import android.util.TypedValue
import android.widget.TextView
import com.quran.mobile.recitation.R
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import timber.log.Timber
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * QuranApp: Aufnahme einer Rezitationssitzung, damit man zu einem Fehler hören kann, wie man die Stelle rezitiert hat.
 *
 * Alles, was an die Erkennung geht, wird als 16 kHz mono 16 bit in eine Datei im Cache geschrieben (rund 115 MB je
 * Stunde). Die Datei bleibt nur auf dem Gerät und wird beim Start der nächsten Sitzung überschrieben.
 */
object RecitationAudioLog {

  const val SAMPLE_RATE = 16_000

  private var file: File? = null
  private var out: BufferedOutputStream? = null
  private var written = 0L
  private val bytes = ByteBuffer.allocate(16_000).order(ByteOrder.LITTLE_ENDIAN)

  /** Neue Sitzung: alte Aufnahme verwerfen. */
  @Synchronized
  fun reset(context: Context) {
    runCatching { out?.close() }
    val target = File(context.cacheDir, "recitation-audio.pcm")
    target.delete()
    file = target
    out = runCatching { BufferedOutputStream(FileOutputStream(target), 64 * 1024) }
      .onFailure { Timber.w(it, "Rezitationsaufnahme nicht möglich") }
      .getOrNull()
    written = 0
  }

  /** Bisher aufgenommene Samples (Position, an der die nächsten [append] landen). */
  @Synchronized
  fun position(): Long = written

  /** Vom Aufnahme-Thread: dieselben Samples, die an die Erkennung gehen. */
  @Synchronized
  fun append(samples: FloatArray, count: Int) {
    val stream = out ?: return
    try {
      var i = 0
      while (i < count) {
        bytes.clear()
        while (i < count && bytes.remaining() >= 2) {
          bytes.putShort((samples[i].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort())
          i++
        }
        stream.write(bytes.array(), 0, bytes.position())
      }
      written += count
    } catch (e: Exception) {
      Timber.w(e, "Rezitationsaufnahme: Schreiben fehlgeschlagen")
      out = null
    }
  }

  /** Samples [from] bis [to] (so weit schon aufgenommen); leer, wenn nichts da ist. */
  @Synchronized
  fun read(from: Long, to: Long): ShortArray {
    val source = file ?: return ShortArray(0)
    runCatching { out?.flush() }
    val start = from.coerceIn(0, written)
    val end = to.coerceIn(start, written)
    val count = (end - start).toInt()
    if (count <= 0) return ShortArray(0)
    return try {
      RandomAccessFile(source, "r").use { raf ->
        val buffer = ByteArray(count * 2)
        raf.seek(start * 2)
        raf.readFully(buffer)
        val result = ShortArray(count)
        ByteBuffer.wrap(buffer).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(result)
        result
      }
    } catch (e: Exception) {
      Timber.w(e, "Rezitationsaufnahme: Lesen fehlgeschlagen")
      ShortArray(0)
    }
  }
}

/**
 * QuranApp: Knopf „Anhören“ zu einem Fehler (im Pop-up und in der Fehlerhistorie); null, wenn es keinen Ausschnitt gibt.
 * [beforePlay] läuft vor dem Abspielen (hält die Aufnahme an, damit der Lautsprecher nicht ins Mikrofon geht).
 */
fun clipButton(
  activity: Activity,
  entry: TilawaRecitationState.HistoryEntry,
  textColor: Int?,
  beforePlay: () -> Unit,
): TextView? {
  if (entry.clipFrom < 0 || entry.clipTo <= entry.clipFrom) return null
  return TextView(activity).apply {
    val density = activity.resources.displayMetrics.density
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
    textColor?.let { setTextColor(it) }
    setPadding(0, (6 * density).toInt(), (12 * density).toInt(), (6 * density).toInt())
    fun label() = setText(if (RecitationClipPlayer.isPlaying(entry)) R.string.tilawa_clip_stop else R.string.tilawa_clip_play)
    label()
    setOnClickListener {
      if (RecitationClipPlayer.isPlaying(entry)) {
        RecitationClipPlayer.stop()
      } else {
        beforePlay()
        RecitationClipPlayer.play(entry, RecitationAudioLog.read(entry.clipFrom, entry.clipTo)) { label() }
        label()
      }
    }
  }
}

/** QuranApp: spielt einen Ausschnitt der Rezitationsaufnahme ab; immer nur einer gleichzeitig. */
object RecitationClipPlayer {

  private val main = Handler(Looper.getMainLooper())
  private var track: AudioTrack? = null
  private var onEnd: (() -> Unit)? = null
  private var playingKey: Any? = null

  val isPlaying: Boolean get() = track != null

  /** Spielt gerade den Ausschnitt [key]? */
  fun isPlaying(key: Any): Boolean = track != null && playingKey == key

  /** Spielt [samples]; [onEnded] kommt (auf dem Hauptthread) am Ende oder beim Stoppen. */
  fun play(key: Any, samples: ShortArray, onEnded: () -> Unit) {
    stop()
    if (samples.isEmpty()) {
      onEnded()
      return
    }
    val t = try {
      AudioTrack.Builder()
        .setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        )
        .setAudioFormat(
          AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(RecitationAudioLog.SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        )
        .setBufferSizeInBytes(samples.size * 2)
        .setTransferMode(AudioTrack.MODE_STATIC)
        .build()
    } catch (e: Exception) {
      Timber.w(e, "Ausschnitt kann nicht abgespielt werden")
      onEnded()
      return
    }
    t.write(samples, 0, samples.size)
    track = t
    playingKey = key
    onEnd = onEnded
    t.notificationMarkerPosition = samples.size
    t.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
      override fun onMarkerReached(track: AudioTrack) {
        main.post { if (this@RecitationClipPlayer.track === track) stop() }
      }

      override fun onPeriodicNotification(track: AudioTrack) {}
    }, main)
    t.play()
  }

  fun stop() {
    val t = track ?: return
    track = null
    playingKey = null
    runCatching { t.stop() }
    t.release()
    val callback = onEnd
    onEnd = null
    callback?.invoke()
  }
}
