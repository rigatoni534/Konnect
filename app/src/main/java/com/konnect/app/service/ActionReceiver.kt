package com.konnect.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.konnect.app.KonnectApp
import com.konnect.app.core.LinkState
import com.konnect.app.core.Packet
import com.konnect.app.core.RemoteFeature
import com.konnect.app.device.FindMyDevice

class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_STOP_RING -> FindMyDevice.stop(context)
            ACTION_DISMISS_REMOTE -> intent.getStringExtra(EXTRA_KEY)?.let {
                KonnectApp.instance.connection.dismissRemoteNotification(it)
            }
            ACTION_ADB_PAIR_CODE -> {
                val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Alerts.KEY_PAIR_CODE)?.toString()
                if (!code.isNullOrBlank()) KonnectApp.instance.adb.submitPairingCode(code)
            }
            ACTION_ALLOW_FEATURE -> {
                val f = intent.getStringExtra(EXTRA_FEATURE)?.let { runCatching { RemoteFeature.valueOf(it) }.getOrNull() }
                if (f != null) KonnectApp.instance.remoteHost.grant(f, intent.getBooleanExtra(EXTRA_ALWAYS, false))
            }
            ACTION_FIND_REMOTE -> KonnectApp.instance.connection.sendCommand(com.konnect.app.core.Action.FIND_DEVICE)
            ACTION_NOTIF_ACTION -> handleNotifAction(context, intent)
            ACTION_STOP_SHARING -> KonnectApp.instance.remoteHost.stopAll()
        }
    }

    /** A button (or inline reply) on a mirrored notification: forward it to the device it came from. */
    private fun handleNotifAction(context: Context, intent: Intent) {
        val key = intent.getStringExtra(EXTRA_KEY) ?: return
        val index = intent.getIntExtra(EXTRA_INDEX, -1)
        if (index < 0) return
        val connection = KonnectApp.instance.connection
        val reply = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_REPLY)?.toString()
        connection.sendPacket(Packet.NotificationAction(key, index, reply))
        if (reply != null) {
            // Re-post with the reply as history so the inline-reply spinner stops.
            val m = connection.remoteNotifications.value.firstOrNull { it.key == key }
            val from = (connection.state.value as? LinkState.Connected)?.name ?: "your other device"
            if (m != null) Notifications.showMirrored(context, from, m, repliedWith = reply)
        }
    }

    companion object {
        const val ACTION_NOTIF_ACTION = "com.konnect.app.NOTIF_ACTION"
        const val EXTRA_INDEX = "index"
        const val KEY_REPLY = "reply"

        const val ACTION_STOP_RING = "com.konnect.app.STOP_RING"
        const val ACTION_DISMISS_REMOTE = "com.konnect.app.DISMISS_REMOTE"
        const val EXTRA_KEY = "key"
        const val ACTION_ADB_PAIR_CODE = "com.konnect.app.ADB_PAIR_CODE"
        const val ACTION_ALLOW_FEATURE = "com.konnect.app.ALLOW_FEATURE"
        const val ACTION_FIND_REMOTE = "com.konnect.app.FIND_REMOTE"
        const val ACTION_STOP_SHARING = "com.konnect.app.STOP_SHARING"
        const val EXTRA_FEATURE = "feature"
        const val EXTRA_ALWAYS = "always"
    }
}
