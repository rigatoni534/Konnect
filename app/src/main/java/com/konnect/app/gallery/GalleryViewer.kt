package com.konnect.app.gallery

import android.content.Context
import com.konnect.app.core.Packet

/** Browses the other device's photos. STUB. */
class GalleryViewer(private val context: Context) {
    /** GalleryPage from the other device. */
    fun onPacket(p: Packet, peer: String) = Unit

    fun onDisconnected() = Unit
}
