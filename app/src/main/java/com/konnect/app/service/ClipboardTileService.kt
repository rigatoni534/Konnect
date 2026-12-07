package com.konnect.app.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.konnect.app.KonnectApp
import com.konnect.app.clip.SendClipboardActivity
import com.konnect.app.core.LinkState

/** Quick Settings tile: one tap sends the clipboard to the paired device. */
class ClipboardTileService : TileService() {
    override fun onStartListening() {
        val connected = KonnectApp.instance.connection.state.value is LinkState.Connected
        qsTile?.apply {
            state = if (connected) Tile.STATE_INACTIVE else Tile.STATE_UNAVAILABLE
            if (Build.VERSION.SDK_INT >= 29) subtitle = if (connected) "Tap to send" else "Not connected"
            updateTile()
        }
    }

    override fun onClick() {
        // Android only lets the focused app read the clipboard, so hand off to a tiny activity.
        val intent = Intent(this, SendClipboardActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }
}
