package com.konnect.app.media

import android.content.Context
import com.konnect.app.core.Action
import com.konnect.app.device.ControlResult

/** Reads this device's active media session and sends Packet.NowPlaying. STUB. */
class NowPlayingHost(private val context: Context) {
    /** A link came up: send what's playing now and start watching. */
    fun onConnected() = Unit

    fun onDisconnected() = Unit

    /**
     * Runs MEDIA_PLAY_PAUSE / MEDIA_NEXT / MEDIA_PREVIOUS / MEDIA_SEEK (value = seconds) on the
     * active media session. Returns null when there's no session, so Controls falls back to keys.
     */
    fun control(action: Action, value: Float?): ControlResult? = null
}
