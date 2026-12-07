package com.konnect.app.telephony

import android.content.Context
import com.konnect.app.core.Packet
import com.konnect.app.device.ControlResult

/**
 * Phone side: watches incoming calls and sends Packet.CallState. Other side: shows the call
 * notification with Silence / Decline. STUB.
 */
class CallWatcher(private val context: Context) {
    /** A link came up: start watching calls (if allowed). */
    fun onConnected() = Unit

    /** CallState from the phone. */
    fun onCallState(p: Packet.CallState, peer: String) = Unit

    fun onDisconnected() = Unit

    /** Phone side: silence the ringer for the current call (Action.CALL_SILENCE). */
    fun silence(): ControlResult = ControlResult(false, "Not available yet")

    /** Phone side: decline/end the current call (Action.CALL_DECLINE). */
    fun decline(): ControlResult = ControlResult(false, "Not available yet")
}
