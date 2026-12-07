package com.konnect.app.telephony

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.konnect.app.KonnectApp
import com.konnect.app.R
import com.konnect.app.core.Action
import com.konnect.app.core.CallStateType
import com.konnect.app.core.Packet
import com.konnect.app.device.ControlResult
import com.konnect.app.device.Permissions
import com.konnect.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Phone side: watches incoming calls and sends Packet.CallState. Other side: shows the call
 * notification with Silence / Decline.
 */
class CallWatcher(private val context: Context) {
    private val app get() = KonnectApp.instance
    private val names = ContactNames(context)
    private val machine = CallStateMachine()
    private var receiver: BroadcastReceiver? = null
    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var ringMuted = false

    // ------------------------------------------------------------------ phone side: watching

    /** A link came up: start watching calls (if allowed). */
    fun onConnected() {
        if (!app.connection.peerSupports(3)) return
        if (!app.prefs.settings.value.shareCalls || !Permissions.callsGranted(context)) return
        synchronized(lock) {
            if (receiver != null) return
            machine.reset()
            val r = object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) = onPhoneState(intent)
            }
            val ok = runCatching {
                ContextCompat.registerReceiver(
                    context, r, IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED),
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
            }.isSuccess
            if (ok) receiver = r
        }
    }

    @Suppress("DEPRECATION")
    private fun onPhoneState(intent: Intent) {
        val state = when (intent.getStringExtra(TelephonyManager.EXTRA_STATE)) {
            TelephonyManager.EXTRA_STATE_RINGING -> PhoneState.RINGING
            TelephonyManager.EXTRA_STATE_OFFHOOK -> PhoneState.OFFHOOK
            TelephonyManager.EXTRA_STATE_IDLE -> PhoneState.IDLE
            else -> return
        }
        // The number needs READ_CALL_LOG; without it we still report "someone is calling".
        val number = runCatching { intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER) }.getOrNull()
        if (state == PhoneState.IDLE && ringMuted) {
            ringMuted = false
            runCatching {
                context.getSystemService(AudioManager::class.java)
                    .adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_UNMUTE, 0)
            }
        }
        val update = machine.onState(state, number) ?: return
        // Contact lookups hit a content provider, so keep them off the main thread.
        scope.launch {
            val name = if (update.number.isNotBlank()) names.nameFor(update.number) else ""
            runCatching { app.connection.sendPacket(Packet.CallState(update.state, update.number, name)) }
        }
    }

    fun onDisconnected() {
        synchronized(lock) {
            receiver?.let { runCatching { context.unregisterReceiver(it) } }
            receiver = null
            machine.reset()
            names.clear()
        }
        CallNotifications.cancel(context)
    }

    // ------------------------------------------------------------------ other side: notification

    /** CallState from the phone. */
    fun onCallState(p: Packet.CallState, peer: String) {
        when (p.state) {
            CallStateType.RINGING -> CallNotifications.ringing(context, p, peer)
            CallStateType.ACTIVE -> CallNotifications.active(context, p, peer)
            CallStateType.ENDED -> CallNotifications.cancel(context)
            CallStateType.MISSED -> CallNotifications.missed(context, p, peer)
        }
    }

    // ------------------------------------------------------------------ phone side: controls

    /** Phone side: silence the ringer for the current call (Action.CALL_SILENCE). */
    @SuppressLint("MissingPermission")
    fun silence(): ControlResult {
        runCatching {
            val telecom = context.getSystemService(TelecomManager::class.java)
            telecom.silenceRinger() // needs MODIFY_PHONE_STATE, or being the default dialer
            return ControlResult(true, "Ringer silenced")
        }
        runCatching {
            val audio = context.getSystemService(AudioManager::class.java)
            audio.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_MUTE, 0)
            ringMuted = true // unmuted again when the call ends
            return ControlResult(true, "Ringer muted")
        }
        if (adb("input keyevent 164")) return ControlResult(true, "Ringer silenced")
        return ControlResult(
            false,
            "Couldn't silence the call. Set up ADB in Konnect → Remote on ${app.prefs.deviceName.value}, or use the phone.",
        )
    }

    /** Phone side: decline/end the current call (Action.CALL_DECLINE). */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun decline(): ControlResult {
        if (Permissions.granted(context, android.Manifest.permission.ANSWER_PHONE_CALLS)) {
            val ended = runCatching {
                context.getSystemService(TelecomManager::class.java).endCall()
            }.getOrDefault(false)
            if (ended) return ControlResult(true, "Call ended")
        }
        if (adb("input keyevent KEYCODE_ENDCALL")) return ControlResult(true, "Call ended")
        return ControlResult(
            false,
            "Allow Phone permission in Konnect on ${app.prefs.deviceName.value} (Settings → Permissions) to decline calls.",
        )
    }

    private fun adb(command: String): Boolean {
        val adb = app.adb
        if (!adb.selfConnected) return false
        return runCatching { adb.shellBlocking(command).ok }.getOrDefault(false)
    }
}

/** The incoming-call notifications shown on the device that isn't taking the call. */
internal object CallNotifications {
    const val CHANNEL_CALLS = "calls"
    const val CHANNEL_MISSED = "missed_calls"
    private const val ID_CALL = 31
    private const val ID_MISSED = 32

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_CALLS, "Phone calls", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Shows when your phone is ringing"
                setSound(null, null)
                enableVibration(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_MISSED, "Missed calls", NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    private fun label(p: Packet.CallState) =
        p.name.ifBlank { p.number.ifBlank { "Unknown caller" } }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun action(context: Context, title: String, what: String, code: Int): NotificationCompat.Action {
        val intent = Intent(context, CallActionReceiver::class.java).setAction(what)
        val pi = PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Action.Builder(0, title, pi).build()
    }

    @SuppressLint("MissingPermission")
    private fun notify(context: Context, id: Int, n: android.app.Notification) {
        runCatching {
            createChannels(context)
            NotificationManagerCompat.from(context).notify(id, n)
        }
    }

    fun ringing(context: Context, p: Packet.CallState, peer: String) {
        createChannels(context)
        val who = label(p)
        val n = NotificationCompat.Builder(context, CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_stat_konnect)
            .setContentTitle("$who is calling")
            .setContentText("Incoming call on $peer")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setTimeoutAfter(90_000)
            .setContentIntent(openApp(context))
            .addAction(action(context, "Silence", CallActionReceiver.ACTION_SILENCE, 1))
            .addAction(action(context, "Decline", CallActionReceiver.ACTION_DECLINE, 2))
            .build()
        notify(context, ID_CALL, n)
    }

    fun active(context: Context, p: Packet.CallState, peer: String) {
        createChannels(context)
        val n = NotificationCompat.Builder(context, CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_stat_konnect)
            .setContentTitle("On a call with ${label(p)}")
            .setContentText("On $peer")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setUsesChronometer(true)
            .setTimeoutAfter(4 * 60 * 60_000L)
            .setContentIntent(openApp(context))
            .addAction(action(context, "End call", CallActionReceiver.ACTION_DECLINE, 2))
            .build()
        notify(context, ID_CALL, n)
    }

    fun missed(context: Context, p: Packet.CallState, peer: String) {
        cancel(context)
        createChannels(context)
        val n = NotificationCompat.Builder(context, CHANNEL_MISSED)
            .setSmallIcon(R.drawable.ic_stat_konnect)
            .setContentTitle("Missed call from ${label(p)}")
            .setContentText("On $peer")
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
        notify(context, ID_MISSED, n)
    }

    fun cancel(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(ID_CALL) }
    }
}

/** Handles the Silence / Decline buttons on the call notification. */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = runCatching { KonnectApp.instance }.getOrNull() ?: return
        when (intent.action) {
            ACTION_SILENCE -> app.connection.sendCommand(Action.CALL_SILENCE)
            ACTION_DECLINE -> app.connection.sendCommand(Action.CALL_DECLINE)
        }
    }

    companion object {
        const val ACTION_SILENCE = "com.konnect.app.CALL_SILENCE"
        const val ACTION_DECLINE = "com.konnect.app.CALL_DECLINE"
    }
}
