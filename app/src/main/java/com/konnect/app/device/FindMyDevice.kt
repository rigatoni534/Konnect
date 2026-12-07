package com.konnect.app.device

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import android.os.Looper
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.konnect.app.R
import com.konnect.app.service.ActionReceiver
import com.konnect.app.service.Notifications

/** Rings loudly (even on silent) for 30 seconds so you can find the device. */
object FindMyDevice {
    private var player: MediaPlayer? = null
    private var savedVolume: Int? = null
    private var savedMusicVolume: Int? = null
    private val main = Handler(Looper.getMainLooper())

    fun start(context: Context) = main.post {
        if (player != null) return@post
        val audio = context.getSystemService(AudioManager::class.java)
        savedVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)

        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        player = uri?.let { play(context, it, AudioAttributes.USAGE_ALARM) }
        if (player == null) {
            // No system alarm sound (e.g. ChromeOS): play a built-in beep on the media stream,
            // which is what reaches the speakers on Chromebooks, at full volume.
            savedMusicVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0)
            player = runCatching { Uri.fromFile(beepFile(context)) }.getOrNull()
                ?.let { play(context, it, AudioAttributes.USAGE_MEDIA) }
        }

        vibrator(context)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 400), 0))

        val stop = PendingIntent.getBroadcast(
            context, 1, Intent(context, ActionReceiver::class.java).setAction(ActionReceiver.ACTION_STOP_RING),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, Notifications.CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_konnect)
            .setContentTitle("Here I am!")
            .setContentText("Your other device is looking for this one.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .addAction(0, "Stop", stop)
            .build()
        Notifications.notify(context, Notifications.ID_FIND, n)
        main.postDelayed({ stop(context) }, 30_000)
    }

    private fun play(context: Context, uri: Uri, usage: Int): MediaPlayer? = runCatching {
        MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            setDataSource(context, uri)
            isLooping = true
            prepare()
            start()
        }
    }.onFailure { Log.w("KonnectFind", "Can't play $uri", it) }.getOrNull()

    /** A loud two-tone beep (16-bit mono WAV), generated once into the cache. */
    private fun beepFile(context: Context): File {
        val file = File(context.cacheDir, "find_beep.wav")
        if (file.length() > 0) return file
        val rate = 44_100
        val samples = ShortArray(rate) // 1 s loop: 880 Hz, 1320 Hz, then a short gap
        for (i in samples.indices) {
            val t = i.toDouble() / rate
            val freq = when {
                t < 0.35 -> 880.0
                t < 0.70 -> 1320.0
                else -> 0.0
            }
            val fade = minOf(1.0, (t % 0.35) / 0.01, (0.35 - t % 0.35) / 0.01)
            samples[i] = if (freq == 0.0) 0 else (sin(2 * PI * freq * t) * 30_000 * fade).toInt().toShort()
        }
        val data = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { data.putShort(it) }
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + data.capacity()); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(rate); putInt(rate * 2)
            putShort(2); putShort(16)
            put("data".toByteArray()); putInt(data.capacity())
        }
        file.outputStream().use { it.write(header.array()); it.write(data.array()) }
        return file
    }

    private fun vibrator(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)

    fun stop(context: Context) = main.post {
        main.removeCallbacksAndMessages(null)
        player?.runCatching { stop(); release() }
        player = null
        vibrator(context)?.cancel()
        savedVolume?.let {
            context.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, it, 0)
        }
        savedVolume = null
        savedMusicVolume?.let {
            context.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_MUSIC, it, 0)
        }
        savedMusicVolume = null
        Notifications.cancel(context, Notifications.ID_FIND)
    }
}
