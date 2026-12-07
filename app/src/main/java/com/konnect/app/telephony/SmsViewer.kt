package com.konnect.app.telephony

import android.content.Context
import com.konnect.app.core.Packet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Shows the other phone's text messages here. STUB. */
class SmsViewer(private val context: Context) {
    private val _unread = MutableStateFlow(0)
    /** Unread conversations, for the Messages tab badge. */
    val unread: StateFlow<Int> = _unread.asStateFlow()

    /** SmsThreads / SmsMessages / SmsSendResult / SmsReceived from the phone. */
    fun onPacket(p: Packet, peer: String) = Unit

    fun onDisconnected() = Unit
}
