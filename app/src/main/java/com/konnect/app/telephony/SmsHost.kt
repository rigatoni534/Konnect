package com.konnect.app.telephony

import android.content.Context
import com.konnect.app.core.Packet

/** Serves this phone's text messages to the other device (needs RemoteFeature.MESSAGES consent). STUB. */
class SmsHost(private val context: Context) {
    /** SmsThreadsRequest / SmsMessagesRequest / SmsSend from the other device. */
    fun onPacket(p: Packet, peer: String) = Unit

    /** A link came up. */
    fun onConnected() = Unit

    fun onDisconnected() = Unit
}
