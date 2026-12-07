package com.konnect.app.clip

import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.konnect.app.KonnectApp

/**
 * Invisible activity. Android only lets the app that has input focus read the clipboard, so the
 * Quick Settings tile, the status notification and the share sheet all route through here.
 */
class SendClipboardActivity : Activity() {
    private var handled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.action == Intent.ACTION_SEND) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (text != null) {
                finishWith(text)
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || handled) return
        val clip = getSystemService(ClipboardManager::class.java).primaryClip
        val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        finishWith(text)
    }

    private fun finishWith(text: String?) {
        if (handled) return
        handled = true
        val connection = KonnectApp.instance.connection
        val msg = when {
            !connection.isConnected -> "Konnect isn't connected"
            text.isNullOrEmpty() -> "Clipboard is empty"
            connection.sendClipboard(text) -> "Sent to your other device"
            else -> "Clipboard sync is turned off"
        }
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        finish()
    }
}
