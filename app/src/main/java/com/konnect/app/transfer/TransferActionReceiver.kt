package com.konnect.app.transfer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.konnect.app.KonnectApp

/** Handles the "Cancel" button on a transfer's progress notification. */
class TransferActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_CANCEL) return
        val id = intent.getLongExtra(EXTRA_ID, -1)
        if (id > 0) KonnectApp.instance.transfers.cancel(id)
    }

    companion object {
        const val ACTION_CANCEL = "com.konnect.app.TRANSFER_CANCEL"
        const val EXTRA_ID = "transfer_id"
    }
}
