package com.konnect.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.konnect.app.KonnectApp

/** Starts the background link after a reboot or app update, if any device is paired. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) Alerts.updated(context)
        if (KonnectApp.instance.prefs.paired.value.isNotEmpty()) {
            KonnectService.start(context)
        }
    }
}
