package com.konnect.app.clip

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import com.konnect.app.KonnectApp
import com.konnect.app.core.LinkState

/**
 * Invisible share target for files (ACTION_SEND / ACTION_SEND_MULTIPLE). Plain text goes to
 * [SendClipboardActivity]; if a text-only share lands here anyway it's sent as clipboard text.
 */
class ShareToKonnectActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handle(intent)
        finish()
    }

    private fun handle(intent: Intent?) {
        val app = KonnectApp.instance
        val connection = app.connection
        val uris = uris(intent)
        if (uris.isEmpty()) {
            val text = intent?.getStringExtra(Intent.EXTRA_TEXT)
            val msg = when {
                !connection.isConnected -> "Not connected"
                text != null && connection.sendClipboard(text) -> "Sent to your other device"
                else -> "Nothing to send"
            }
            toast(msg)
            return
        }
        val peer = (connection.state.value as? LinkState.Connected)?.name
        if (peer == null) {
            toast("Not connected")
            return
        }
        if (!connection.peerSupports(3)) {
            toast("Update Konnect on $peer to send files")
            return
        }
        // Files are opened immediately (inside send) while this share's read permission is alive.
        app.transfers.send(uris)
        toast(if (uris.size == 1) "Sending to $peer" else "Sending ${uris.size} files to $peer")
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    @Suppress("DEPRECATION")
    private fun uris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        val found = LinkedHashSet<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val u = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                if (u != null) found += u
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val l = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                l?.let { found += it }
            }
        }
        intent.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { found += it }
        }
        return found.toList()
    }
}
