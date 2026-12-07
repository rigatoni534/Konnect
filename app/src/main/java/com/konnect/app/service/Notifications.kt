package com.konnect.app.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import android.net.Uri
import com.konnect.app.KonnectApp
import com.konnect.app.R
import com.konnect.app.clip.SendClipboardActivity
import com.konnect.app.core.MirroredNotification
import com.konnect.app.core.unb64
import com.konnect.app.ui.MainActivity
import com.konnect.app.ui.widget.RingBitmap

object Notifications {
    const val CHANNEL_SERVICE = "service"
    const val CHANNEL_MIRROR = "mirrored"
    const val CHANNEL_ALERTS = "alerts"
    /** Heads-up channel for typing the Wireless-debugging code while the pairing dialog stays visible. */
    const val CHANNEL_PAIR_CODE = "adb_pair_code"

    const val ID_SERVICE = 1
    const val ID_FIND = 2
    const val ID_PANEL_PROMPT = 3
    const val ID_PAIRING = 4
    private const val MIRROR_GROUP = "konnect.mirrored"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_SERVICE, "Connection status", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shows while Konnect is keeping your devices linked"
                    setShowBadge(false)
                },
                NotificationChannel(CHANNEL_MIRROR, "Notifications from your other device", NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CHANNEL_ALERTS, "Pairing, find my device and prompts", NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CHANNEL_PAIR_CODE, "ADB pairing code", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Pops up over Wireless debugging so you can type the code while you can still see it"
                    setSound(null, null)
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 40)
                    setShowBadge(false)
                },
            )
        )
    }

    fun canPost(context: Context) =
        Build.VERSION.SDK_INT < 33 || context.applicationInfo.targetSdkVersion < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // checked by canPost()
    fun notify(context: Context, id: Int, n: Notification, tag: String? = null) {
        if (!canPost(context)) return
        runCatching { NotificationManagerCompat.from(context).notify(tag, id, n) }
    }

    fun cancel(context: Context, id: Int, tag: String? = null) =
        NotificationManagerCompat.from(context).cancel(tag, id)

    private fun openApp(context: Context) = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE,
    )

    /**
     * The always-on status notification. When connected it is colorized and shows the other
     * device's battery as a wavy ring icon plus a progress bar (Android 16's ProgressStyle).
     */
    fun serviceNotification(
        context: Context,
        title: String,
        text: String,
        battery: Int? = null,
        charging: Boolean = false,
        connected: Boolean = false,
    ): Notification {
        val sendClip = PendingIntent.getActivity(
            context, 10,
            Intent(context, SendClipboardActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val brand = 0xFF4F3FCC.toInt()
        val b = NotificationCompat.Builder(context, CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_konnect)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setColor(brand)
            .setContentIntent(openApp(context))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (connected) {
            b.setColorized(true)
            b.addAction(0, "Send clipboard", sendClip)
            val find = PendingIntent.getBroadcast(
                context, 11,
                Intent(context, ActionReceiver::class.java).setAction(ActionReceiver.ACTION_FIND_REMOTE),
                PendingIntent.FLAG_IMMUTABLE,
            )
            b.addAction(0, "Find device", find)
        }
        if (connected && battery != null && battery >= 0) {
            b.setLargeIcon(
                RingBitmap.render(battery, charging, 192, indicator = 0xFFFFFFFF.toInt(), track = 0x55FFFFFF, text = 0xFFFFFFFF.toInt())
            )
            val color = when {
                charging -> 0xFF7AD9A1.toInt()
                battery <= 15 -> 0xFFFF8A80.toInt()
                else -> 0xFFC6BFFF.toInt()
            }
            b.setStyle(
                NotificationCompat.ProgressStyle()
                    .setStyledByProgress(true)
                    .setProgress(battery)
                    .addProgressSegment(NotificationCompat.ProgressStyle.Segment(100).setColor(color))
            )
            b.setShortCriticalText("$battery%")
        }
        return b.build()
    }

    fun pairingRequest(context: Context, deviceName: String, code: String) {
        val n = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_konnect)
            .setContentTitle("Pair with $deviceName?")
            .setContentText("Open Konnect and check that both screens show $code")
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        notify(context, ID_PAIRING, n)
    }

    /** Shows a notification that came from the other device. */
    fun showMirrored(context: Context, from: String, m: MirroredNotification, repliedWith: String? = null) {
        val dismissRemote = PendingIntent.getBroadcast(
            context, m.key.hashCode(),
            Intent(context, ActionReceiver::class.java)
                .setAction(ActionReceiver.ACTION_DISMISS_REMOTE)
                .putExtra(ActionReceiver.EXTRA_KEY, m.key),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val icon = m.iconPng?.let { runCatching { it.unb64() }.getOrNull() }
            ?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        val b = NotificationCompat.Builder(context, CHANNEL_MIRROR)
            .setSmallIcon(R.drawable.ic_stat_konnect)
            .setLargeIcon(icon)
            .setContentTitle(m.title.ifBlank { m.appName })
            .setContentText(m.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(m.text))
            .setSubText("${m.appName} · $from")
            .setWhen(m.time)
            .setShowWhen(true)
            .setGroup(MIRROR_GROUP)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .setDeleteIntent(dismissRemote) // swiping it away here dismisses it on the other device too
            .addAction(0, "Dismiss on $from", dismissRemote)
        if (repliedWith != null) b.setRemoteInputHistory(arrayOf<CharSequence>(repliedWith))
        // Reply / other buttons only work when the other device understands NotificationAction.
        if (KonnectApp.instance.connection.peerSupports(3)) {
            m.actions.take(3).forEach { a ->
                val request = java.util.Objects.hash(m.key, a.index)
                val intent = Intent(context, ActionReceiver::class.java)
                    .setAction(ActionReceiver.ACTION_NOTIF_ACTION)
                    .setData(Uri.parse("konnect://notif-action/${Uri.encode(m.key)}/${a.index}"))
                    .putExtra(ActionReceiver.EXTRA_KEY, m.key)
                    .putExtra(ActionReceiver.EXTRA_INDEX, a.index)
                if (a.isReply) {
                    val input = RemoteInput.Builder(ActionReceiver.KEY_REPLY).setLabel("Reply to ${m.title.ifBlank { m.appName }}").build()
                    val pi = PendingIntent.getBroadcast(
                        context, request, intent, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                    b.addAction(
                        NotificationCompat.Action.Builder(0, a.title, pi)
                            .addRemoteInput(input)
                            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
                            .setShowsUserInterface(false)
                            .build()
                    )
                } else {
                    val pi = PendingIntent.getBroadcast(
                        context, request, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                    b.addAction(0, a.title, pi)
                }
            }
        }
        notify(context, m.key.hashCode(), b.build(), tag = "mirror")
    }

    fun cancelMirrored(context: Context, key: String) = cancel(context, key.hashCode(), tag = "mirror")
}
