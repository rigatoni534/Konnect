package com.konnect.app.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.konnect.app.R
import com.konnect.app.core.RemoteFeature
import com.konnect.app.ui.MainActivity

/** Notifications for ADB pairing, remote-feature consent, device watch and updates. */
object Alerts {
    const val ID_ADB_PAIR = 20
    const val ID_CONSENT = 21
    const val ID_WATCH_BATTERY = 22
    const val ID_WATCH_LEFT = 23
    const val ID_UPDATE = 24
    const val ID_ADB_CODE = 26
    const val KEY_PAIR_CODE = "pair_code"

    private fun base(context: Context) = NotificationCompat.Builder(context, Notifications.CHANNEL_ALERTS)
        .setSmallIcon(R.drawable.ic_stat_konnect)
        .setColor(0xFF4F3FCC.toInt())

    private fun openApp(context: Context, tab: String? = null) = PendingIntent.getActivity(
        context, tab.hashCode(),
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(MainActivity.EXTRA_TAB, tab),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    // ---------------------------------------------------------------- ADB pairing

    fun adbPairingWaiting(context: Context) {
        val dev = PendingIntent.getActivity(
            context, 30,
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = base(context)
            .setContentTitle("Pair Konnect with Wireless debugging")
            .setContentText("Open Wireless debugging → Pair device with pairing code")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "1. Open Developer options → Wireless debugging and turn it on.\n" +
                        "2. Tap \"Pair device with pairing code\".\n" +
                        "3. A box to type the code will appear here."
                )
            )
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(dev)
            .addAction(0, "Open Developer options", dev)
            .build()
        Notifications.notify(context, ID_ADB_PAIR, n)
    }

    /**
     * Heads-up prompt for the code. It uses its own channel and ID so it pops over the Wireless
     * debugging dialog (an update to an already-visible notification would arrive silently), and the
     * inline reply opens right there, leaving the code on screen while you type it.
     */
    fun adbPairingEnterCode(context: Context) {
        val reply = PendingIntent.getBroadcast(
            context, 31,
            Intent(context, ActionReceiver::class.java).setAction(ActionReceiver.ACTION_ADB_PAIR_CODE),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val input = RemoteInput.Builder(KEY_PAIR_CODE).setLabel("6-digit pairing code").build()
        val action = NotificationCompat.Action.Builder(0, "Enter code", reply)
            .addRemoteInput(input)
            .setAllowGeneratedReplies(false)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .build()
        Notifications.cancel(context, ID_ADB_PAIR)
        val n = NotificationCompat.Builder(context, Notifications.CHANNEL_PAIR_CODE)
            .setSmallIcon(R.drawable.ic_stat_konnect)
            .setColor(0xFF4F3FCC.toInt())
            .setContentTitle("Type the Wireless debugging code")
            .setContentText("Tap Enter code — the pairing dialog stays visible below")
            .addAction(action)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(false)
            .setTimeoutAfter(5 * 60_000L)
            .build()
        Notifications.notify(context, ID_ADB_CODE, n)
    }

    fun adbPairingInProgress(context: Context) {
        Notifications.cancel(context, ID_ADB_CODE)
        val n = base(context)
            .setContentTitle("Pairing with Wireless debugging…")
            .setProgress(0, 0, true)
            .setSilent(true)
            .setOngoing(true)
            .build()
        Notifications.notify(context, ID_ADB_PAIR, n)
    }

    fun adbPairingResult(context: Context, ok: Boolean, error: String? = null) {
        Notifications.cancel(context, ID_ADB_CODE)
        val text = if (ok) "Konnect can now use ADB on this device." else (error ?: "Check the code and try again from Konnect → Remote.")
        val n = base(context)
            .setContentTitle(if (ok) "ADB paired" else "Pairing failed")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp(context, "remote"))
            .setAutoCancel(true)
            .setTimeoutAfter(if (ok) 8_000 else 30_000)
            .build()
        Notifications.notify(context, ID_ADB_PAIR, n)
    }

    // ---------------------------------------------------------------- Remote consent

    /** Asks before the other device may use [feature] on this one. */
    fun consent(context: Context, from: String, feature: RemoteFeature) {
        fun action(always: Boolean) = PendingIntent.getBroadcast(
            context, feature.ordinal * 2 + if (always) 1 else 0,
            Intent(context, ActionReceiver::class.java)
                .setAction(ActionReceiver.ACTION_ALLOW_FEATURE)
                .putExtra(ActionReceiver.EXTRA_FEATURE, feature.name)
                .putExtra(ActionReceiver.EXTRA_ALWAYS, always),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = base(context)
            .setContentTitle("Allow $from to ${feature.label}?")
            .setContentText("Tap Allow, then try again on $from.")
            .addAction(0, "Allow once", action(false))
            .addAction(0, "Always allow", action(true))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setTimeoutAfter(120_000)
            .build()
        Notifications.notify(context, ID_CONSENT, n)
    }

    /** Used when the camera can't be opened from the background: one tap opens it. */
    fun cameraTapToStart(context: Context, from: String, intent: Intent) {
        val pi = PendingIntent.getActivity(context, 40, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = base(context)
            .setContentTitle("$from wants to use this camera")
            .setContentText("Tap to start sharing the camera")
            .setContentIntent(pi)
            .addAction(0, "Share camera", pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setTimeoutAfter(60_000)
            .build()
        Notifications.notify(context, ID_CONSENT, n)
    }

    // ---------------------------------------------------------------- Device watch

    fun watchBattery(context: Context, title: String, text: String) {
        val n = base(context)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .build()
        Notifications.notify(context, ID_WATCH_BATTERY, n)
    }

    fun watchLeftBehind(context: Context, name: String) {
        val n = base(context)
            .setContentTitle("$name is out of range")
            .setContentText("Did you leave it behind? Konnect lost the connection.")
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        Notifications.notify(context, ID_WATCH_LEFT, n)
    }

    // ---------------------------------------------------------------- Updates

    fun updateAvailable(context: Context, version: String) {
        // Installing must start from the foreground, so the action opens Konnect first.
        val install = PendingIntent.getActivity(
            context, 50,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MainActivity.EXTRA_TAB, "settings")
                .putExtra(MainActivity.EXTRA_ACTION, MainActivity.ACTION_INSTALL_UPDATE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = base(context)
            .setContentTitle("Konnect $version is available")
            .setContentText("Tap Install to update. Update both devices.")
            .setContentIntent(openApp(context, "settings"))
            .addAction(0, "Install", install)
            .setAutoCancel(true)
            .build()
        Notifications.notify(context, ID_UPDATE, n)
    }

    /** Android stops the app to install an update; this tells you it worked and reopens Konnect. */
    fun updated(context: Context) {
        Notifications.cancel(context, ID_UPDATE)
        val n = base(context)
            .setContentTitle("Konnect updated to ${com.konnect.app.BuildConfig.VERSION_NAME}")
            .setContentText("Tap to open. Update your other device too.")
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .setTimeoutAfter(10 * 60_000L)
            .build()
        Notifications.notify(context, ID_UPDATE, n)
    }
}
