package com.konnect.app.media

import android.content.Context
import com.konnect.app.core.Packet

/** Holds what's playing on the other device. STUB. */
class NowPlayingViewer(private val context: Context) {
    /** NowPlaying / NowPlayingCleared from the other device. */
    fun onPacket(p: Packet) = Unit

    fun onDisconnected() = Unit
}
