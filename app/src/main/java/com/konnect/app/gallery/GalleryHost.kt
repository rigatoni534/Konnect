package com.konnect.app.gallery

import android.content.Context
import com.konnect.app.core.Packet

/** Serves this device's photos to the other device (needs RemoteFeature.PHOTOS consent). STUB. */
class GalleryHost(private val context: Context) {
    /** GalleryRequest / GalleryFetch from the other device. */
    fun onPacket(p: Packet, peer: String) = Unit
}
