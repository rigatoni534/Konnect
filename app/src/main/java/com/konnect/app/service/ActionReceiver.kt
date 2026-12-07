package com.konnect.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.konnect.app.KonnectApp
import com.konnect.app.device.FindMyDevice

class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_STOP_RING -> FindMyDevice.stop(context)
            ACTION_DISMISS_REMOTE -> intent.getStringExtra(EXTRA_KEY)?.let {
                KonnectApp.instance.connection.dismissRemoteNotification(it)
            }
        }
    }

    companion object {
        const val ACTION_STOP_RING = "com.konnect.app.STOP_RING"
        const val ACTION_DISMISS_REMOTE = "com.konnect.app.DISMISS_REMOTE"
        const val EXTRA_KEY = "key"
    }
}
