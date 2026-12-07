package com.konnect.app.transfer

import android.content.Context
import com.konnect.app.core.Packet

/**
 * File transfers in both directions (Konnect 3.1). STUB — implemented by the files/gallery work.
 * Receives FileStart/FileChunk/FileEnd/FileCancel from ConnectionManager.
 */
class TransferManager(private val context: Context) {
    /** Called on the link's read thread for every file_* packet. [peer] is the other device's name. */
    fun onPacket(p: Packet, peer: String) = Unit

    /** The link dropped: fail/clean up every transfer in progress. */
    fun onDisconnected() = Unit
}
