package com.konnect.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.konnect.app.KonnectApp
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
            ACTION_STOP_SHARING -> KonnectApp.instance.remoteHost.stopAll()
        }
    }

    companion object {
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
