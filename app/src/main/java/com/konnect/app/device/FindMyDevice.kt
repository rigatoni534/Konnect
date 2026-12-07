package com.konnect.app.device

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Handler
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
    private val main = Handler(Looper.getMainLooper())

    fun start(context: Context) = main.post {
        if (player != null) return@post
        val audio = context.getSystemService(AudioManager::class.java)
        savedVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)

        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, uri)
                isLooping = true
                prepare()
                start()
            }
        }.getOrNull()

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
        Notifications.cancel(context, Notifications.ID_FIND)
    }
}
